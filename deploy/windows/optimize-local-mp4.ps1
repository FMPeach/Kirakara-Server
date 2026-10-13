[CmdletBinding()]
param(
    [string] $MediaRoot = 'D:\wwwroot\song.kirakara.moe\media',
    [string] $ApplicationConfig = 'D:\wwwroot\bg.kirakara.moe\config\application-production.yml',
    [string] $LogDirectory = 'D:\wwwroot\bg.kirakara.moe\logs',
    [string] $ServiceName = 'KirakaraServer',
    [string] $FfmpegPath = 'C:\ffmpeg\bin\ffmpeg.exe',
    [string] $FfprobePath = 'C:\ffmpeg\bin\ffprobe.exe',
    [string] $PsqlPath = 'C:\Program Files\PostgreSQL\18\bin\psql.exe',
    [string] $OnlyObjectKey = '',
    [switch] $Apply
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

function Read-UInt32BigEndian {
    param([byte[]] $Bytes, [int] $Offset)

    return [uint64] $Bytes[$Offset] * 16777216 `
        + [uint64] $Bytes[$Offset + 1] * 65536 `
        + [uint64] $Bytes[$Offset + 2] * 256 `
        + [uint64] $Bytes[$Offset + 3]
}

function Read-UInt64BigEndian {
    param([byte[]] $Bytes, [int] $Offset)

    $value = [uint64] 0
    for ($index = 0; $index -lt 8; $index++) {
        $value = ($value * [uint64] 256) + [uint64] $Bytes[$Offset + $index]
    }
    return $value
}

function Get-TopLevelBoxes {
    param([string] $Path)

    $stream = [System.IO.File]::Open(
        $Path,
        [System.IO.FileMode]::Open,
        [System.IO.FileAccess]::Read,
        [System.IO.FileShare]::ReadWrite)
    try {
        $position = [uint64] 0
        $boxes = New-Object System.Collections.Generic.List[object]
        while (($position + 8) -le [uint64] $stream.Length -and $boxes.Count -lt 10000) {
            [void] $stream.Seek([int64] $position, [System.IO.SeekOrigin]::Begin)
            $header = New-Object byte[] 16
            if ($stream.Read($header, 0, 8) -ne 8) {
                break
            }

            $size = Read-UInt32BigEndian -Bytes $header -Offset 0
            $type = [System.Text.Encoding]::ASCII.GetString($header, 4, 4)
            $headerSize = [uint64] 8
            if ($size -eq 1) {
                if ($stream.Read($header, 8, 8) -ne 8) {
                    throw "Truncated extended MP4 box header at offset $position"
                }
                $size = Read-UInt64BigEndian -Bytes $header -Offset 8
                $headerSize = [uint64] 16
            } elseif ($size -eq 0) {
                $size = [uint64] $stream.Length - $position
            }

            if ($size -lt $headerSize -or ($position + $size) -gt [uint64] $stream.Length) {
                throw "Invalid MP4 box $type at offset $position with size $size"
            }
            $boxes.Add([pscustomobject] @{ Type = $type; Offset = $position; Size = $size })
            $position += $size
        }
        return $boxes
    } finally {
        $stream.Dispose()
    }
}

function Get-Mp4Layout {
    param([string] $Path)

    $boxes = @(Get-TopLevelBoxes -Path $Path)
    $moov = $boxes | Where-Object Type -eq 'moov' | Select-Object -First 1
    $mdat = $boxes | Where-Object Type -eq 'mdat' | Select-Object -First 1
    $moofCount = @($boxes | Where-Object Type -eq 'moof').Count
    $state = if ($moofCount -gt 0) {
        'FRAGMENTED'
    } elseif ($null -ne $moov -and $null -ne $mdat -and $moov.Offset -lt $mdat.Offset) {
        'FASTSTART'
    } elseif ($null -ne $moov -and $null -ne $mdat) {
        'NEEDS_FASTSTART'
    } else {
        'UNRECOGNIZED'
    }
    return [pscustomobject] @{
        State = $state
        Boxes = $boxes
    }
}

function Get-StreamSignature {
    param([string] $Path)

    $probeOutput = @(& $FfprobePath `
        -v error `
        -show_entries 'stream=index,codec_type,codec_name,width,height,sample_rate,channels' `
        -of json `
        $Path 2>&1)
    if ($LASTEXITCODE -ne 0) {
        throw "ffprobe failed for ${Path}: $($probeOutput -join ' ')"
    }
    $probe = ($probeOutput -join [Environment]::NewLine) | ConvertFrom-Json
    function Get-ProbeProperty {
        param([object] $Stream, [string] $Name)

        $property = $Stream.PSObject.Properties[$Name]
        if ($null -eq $property -or $null -eq $property.Value) {
            return ''
        }
        return [string] $property.Value
    }
    return (@($probe.streams | Sort-Object index | ForEach-Object {
        $values = @(
            Get-ProbeProperty -Stream $_ -Name 'index'
            Get-ProbeProperty -Stream $_ -Name 'codec_type'
            Get-ProbeProperty -Stream $_ -Name 'codec_name'
            Get-ProbeProperty -Stream $_ -Name 'width'
            Get-ProbeProperty -Stream $_ -Name 'height'
            Get-ProbeProperty -Stream $_ -Name 'sample_rate'
            Get-ProbeProperty -Stream $_ -Name 'channels'
        )
        $values -join ':'
    }) -join ';')
}

function ConvertTo-SqlLiteral {
    param([string] $Value)

    return "'$($Value.Replace("'", "''"))'"
}

if (-not (Test-Path -LiteralPath $MediaRoot -PathType Container)) {
    throw "Media root does not exist: $MediaRoot"
}
foreach ($requiredFile in @($ApplicationConfig, $FfmpegPath, $FfprobePath, $PsqlPath)) {
    if (-not (Test-Path -LiteralPath $requiredFile -PathType Leaf)) {
        throw "Required file does not exist: $requiredFile"
    }
}

New-Item -ItemType Directory -Path $LogDirectory -Force | Out-Null
$logPath = Join-Path $LogDirectory (
    'faststart-local-mp4-{0}.log' -f (Get-Date -Format 'yyyyMMdd-HHmmss'))
function Write-RunLog {
    param([string] $Message)

    $line = '{0} {1}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    Write-Output $line
    Add-Content -LiteralPath $logPath -Value $line -Encoding UTF8
}

$config = Get-Content -LiteralPath $ApplicationConfig -Raw
$urlMatch = [regex]::Match(
    $config,
    '(?m)^\s*url:\s*jdbc:postgresql://127\.0\.0\.1:(\d+)/([^\s]+)\s*$')
$userMatch = [regex]::Match($config, '(?m)^\s*username:\s*([^\s]+)\s*$')
$passwordMatch = [regex]::Match($config, '(?m)^\s*password:\s*"([^"]*)"\s*$')
if (-not ($urlMatch.Success -and $userMatch.Success -and $passwordMatch.Success)) {
    throw 'Unable to parse the production datasource configuration'
}

$databasePort = $urlMatch.Groups[1].Value
$databaseName = $urlMatch.Groups[2].Value
$databaseUser = $userMatch.Groups[1].Value
$env:PGPASSWORD = $passwordMatch.Groups[1].Value

function Invoke-DatabaseSql {
    param([string] $Sql)

    $output = @(& $PsqlPath `
        -h 127.0.0.1 `
        -p $databasePort `
        -U $databaseUser `
        -d $databaseName `
        -q `
        -A `
        -t `
        -F '|' `
        -v ON_ERROR_STOP=1 `
        -c $Sql 2>&1)
    if ($LASTEXITCODE -ne 0) {
        throw "Database update failed: $($output -join ' ')"
    }
    return @($output | Where-Object { -not [string]::IsNullOrWhiteSpace([string] $_) })
}

function Update-MediaMetadata {
    param(
        [string] $ObjectKey,
        [long] $Size,
        [string] $Sha256
    )

    $objectKeySql = ConvertTo-SqlLiteral -Value $ObjectKey
    $hashSql = ConvertTo-SqlLiteral -Value $Sha256
    $sql = @"
WITH target_upload AS MATERIALIZED (
    SELECT id, public_uri
    FROM upload_sessions
    WHERE storage_mode = 'LOCAL'
      AND object_key = $objectKeySql
),
updated_upload AS (
    UPDATE upload_sessions upload
    SET actual_size = $Size,
        sha256 = $hashSql
    WHERE upload.id IN (SELECT id FROM target_upload)
    RETURNING upload.id
),
updated_submission_file AS (
    UPDATE submission_files file
    SET size = $Size,
        sha256 = $hashSql
    WHERE file.upload_session_id IN (SELECT id FROM target_upload)
       OR (
           file.provider = 'local'
           AND file.uri IN (SELECT public_uri FROM target_upload)
       )
    RETURNING file.id
),
updated_asset AS (
    UPDATE assets asset
    SET size = $Size,
        sha256 = $hashSql
    WHERE asset.id IN (
        SELECT location.asset_id
        FROM asset_locations location
        WHERE location.upload_session_id IN (SELECT id FROM target_upload)
           OR (
               location.provider = 'local'
               AND location.uri IN (SELECT public_uri FROM target_upload)
           )
    )
    RETURNING asset.id
)
SELECT
    (SELECT count(*) FROM updated_upload),
    (SELECT count(*) FROM updated_submission_file),
    (SELECT count(*) FROM updated_asset);
"@
    $result = @(Invoke-DatabaseSql -Sql $sql)
    $counts = $result | Where-Object { $_ -match '^\d+\|\d+\|\d+$' } | Select-Object -Last 1
    if ($null -eq $counts -or -not $counts.StartsWith('1|')) {
        throw "No unique upload session matched object key ${ObjectKey}: $($result -join ' ')"
    }
    return $counts
}

$files = @(Get-ChildItem -LiteralPath $MediaRoot -File -Recurse |
    Where-Object {
        $_.Extension -ieq '.mp4' `
            -and $_.Name -notlike '.*.faststart-*.mp4'
    } |
    Sort-Object FullName)
if (-not [string]::IsNullOrWhiteSpace($OnlyObjectKey)) {
    $rootPath = [System.IO.Path]::GetFullPath($MediaRoot).TrimEnd('\')
    $selectedPath = [System.IO.Path]::GetFullPath((Join-Path `
        $rootPath `
        $OnlyObjectKey.Replace('/', '\').TrimStart('\')))
    if (-not $selectedPath.StartsWith(
        $rootPath + '\',
        [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "OnlyObjectKey escapes the media root: $OnlyObjectKey"
    }
    $files = @($files | Where-Object {
        $_.FullName.Equals($selectedPath, [System.StringComparison]::OrdinalIgnoreCase)
    })
    if ($files.Count -ne 1) {
        throw "OnlyObjectKey did not resolve to exactly one MP4: $OnlyObjectKey"
    }
}

$converted = 0
$skipped = 0
$failed = 0
Write-RunLog "BEGIN apply=$Apply files=$($files.Count) root=$MediaRoot"

try {
    foreach ($file in $files) {
        $layout = Get-Mp4Layout -Path $file.FullName
        if ($layout.State -eq 'FASTSTART') {
            $skipped++
            Write-RunLog "SKIP already-faststart path=$($file.FullName)"
            continue
        }
        if ($layout.State -eq 'UNRECOGNIZED') {
            $failed++
            Write-RunLog "FAIL unrecognized-layout path=$($file.FullName)"
            continue
        }
        if (-not $Apply) {
            Write-RunLog "PLAN state=$($layout.State) bytes=$($file.Length) path=$($file.FullName)"
            continue
        }

        $token = [Guid]::NewGuid().ToString('N')
        $temporaryPath = Join-Path $file.DirectoryName ".$($file.BaseName).faststart-$token.mp4"
        $backupPath = Join-Path $file.DirectoryName ".$($file.Name).pre-faststart-$token.bak"
        $failedReplacementPath = Join-Path $file.DirectoryName ".$($file.Name).failed-faststart-$token.bak"
        $replaced = $false
        $metadataUpdated = $false

        try {
            Write-RunLog "CONVERT state=$($layout.State) bytes=$($file.Length) path=$($file.FullName)"
            $sourceSignature = Get-StreamSignature -Path $file.FullName
            $ffmpegOutput = @(& $FfmpegPath `
                -hide_banner `
                -nostdin `
                -loglevel error `
                -y `
                -i $file.FullName `
                -map 0 `
                -map_metadata 0 `
                -map_chapters 0 `
                -c copy `
                -movflags '+faststart' `
                $temporaryPath 2>&1)
            if ($LASTEXITCODE -ne 0) {
                throw "ffmpeg failed: $($ffmpegOutput -join ' ')"
            }

            $newLayout = Get-Mp4Layout -Path $temporaryPath
            if ($newLayout.State -ne 'FASTSTART') {
                throw "ffmpeg output is not a flat faststart MP4: $($newLayout.State)"
            }
            $targetSignature = Get-StreamSignature -Path $temporaryPath
            if ($sourceSignature -ne $targetSignature) {
                throw "Stream signature changed: source=$sourceSignature target=$targetSignature"
            }

            $newFile = Get-Item -LiteralPath $temporaryPath
            $newSize = [long] $newFile.Length
            $newHash = (Get-FileHash -LiteralPath $temporaryPath -Algorithm SHA256).Hash.ToLowerInvariant()
            $relativePath = $file.FullName.Substring($MediaRoot.TrimEnd('\').Length).TrimStart('\')
            $objectKey = $relativePath.Replace('\', '/')

            [System.IO.File]::Replace(
                $temporaryPath,
                $file.FullName,
                $backupPath,
                $true)
            $replaced = $true

            try {
                $databaseCounts = Update-MediaMetadata `
                    -ObjectKey $objectKey `
                    -Size $newSize `
                    -Sha256 $newHash
                $metadataUpdated = $true
            } catch {
                [System.IO.File]::Replace(
                    $backupPath,
                    $file.FullName,
                    $failedReplacementPath,
                    $true)
                Remove-Item -LiteralPath $failedReplacementPath -Force -ErrorAction SilentlyContinue
                $replaced = $false
                throw
            }

            Remove-Item -LiteralPath $backupPath -Force
            $converted++
            Write-RunLog "DONE bytes=$newSize sha256=$newHash db=$databaseCounts path=$($file.FullName)"
        } catch {
            if (Test-Path -LiteralPath $temporaryPath -PathType Leaf) {
                Remove-Item -LiteralPath $temporaryPath -Force -ErrorAction SilentlyContinue
            }
            if ($replaced -and -not $metadataUpdated) {
                throw "Fatal rollback failure for $($file.FullName): $($_.Exception.Message)"
            }
            $failed++
            Write-RunLog "FAIL path=$($file.FullName) error=$($_.Exception.Message)"
        }
    }

    if ($Apply -and $converted -gt 0) {
        [void] (Invoke-DatabaseSql -Sql @"
UPDATE catalog_state
SET dirty_at = clock_timestamp(),
    last_error = NULL
WHERE id = 1;
"@)
        Write-RunLog "CATALOG marked-dirty"
        Restart-Service -Name $ServiceName -ErrorAction Stop
        $serviceReady = $false
        for ($attempt = 0; $attempt -lt 45; $attempt++) {
            Start-Sleep -Seconds 1
            $service = Get-Service -Name $ServiceName
            if ($service.Status -eq 'Running') {
                try {
                    $health = Invoke-RestMethod `
                        -Uri 'http://127.0.0.1:8080/actuator/health' `
                        -TimeoutSec 3
                    if ($health.status -eq 'UP') {
                        $serviceReady = $true
                        break
                    }
                } catch {
                    # Continue waiting while Spring Boot initializes.
                }
            }
        }
        if (-not $serviceReady) {
            throw "$ServiceName did not become healthy after restart"
        }
        Write-RunLog "SERVICE healthy name=$ServiceName"

        $catalogReady = $false
        for ($attempt = 0; $attempt -lt 45; $attempt++) {
            $state = @(Invoke-DatabaseSql -Sql @"
SELECT CASE
           WHEN last_published_at IS NOT NULL
            AND (dirty_at IS NULL OR last_published_at >= dirty_at)
           THEN 'READY'
           ELSE 'PENDING'
       END,
       COALESCE(last_error, '')
FROM catalog_state
WHERE id = 1;
"@) | Where-Object { $_ -match '^(READY|PENDING)\|' } | Select-Object -Last 1
            if ($state -eq 'READY|') {
                $catalogReady = $true
                break
            }
            if ($state -like 'PENDING|?*') {
                throw "Catalog publication failed: $state"
            }
            Start-Sleep -Seconds 1
        }
        if (-not $catalogReady) {
            throw 'Catalog JSON was not republished before the timeout'
        }
        Write-RunLog 'CATALOG published'
    }
} finally {
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
}

Write-RunLog "SUMMARY converted=$converted skipped=$skipped failed=$failed log=$logPath"
if ($failed -gt 0) {
    exit 2
}
