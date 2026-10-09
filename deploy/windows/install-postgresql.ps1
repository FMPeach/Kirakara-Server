[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $ArchivePath,

    [Parameter(Mandatory = $true)]
    [string] $VcRedistPath,

    [string] $InstallDirectory = 'C:\Program Files\PostgreSQL\18',
    [string] $DataDirectory = 'D:\Kirakara\data\postgresql',
    [string] $ConfigDirectory = 'D:\wwwroot\bg.kirakara.moe\config',
    [string] $ServiceName = 'postgresql-x64-18',
    [string] $DatabaseName = 'kirakara',
    [string] $DatabaseUser = 'kirakara',
    [string] $AdminUsername = 'FMPeach'
)

$ErrorActionPreference = 'Stop'

function New-RandomSecret {
    param([string] $Prefix)

    $bytes = New-Object byte[] 36
    $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $generator.GetBytes($bytes)
    } finally {
        $generator.Dispose()
    }
    $random = [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', 'A').Replace('/', 'z')
    return $Prefix + $random
}

function Invoke-PostgresCommand {
    param(
        [string] $Psql,
        [string] $Password,
        [string] $Database,
        [string] $Sql
    )

    $previousPassword = $env:PGPASSWORD
    try {
        $env:PGPASSWORD = $Password
        & $Psql --host 127.0.0.1 --port 5432 --username postgres --dbname $Database `
            --no-password --set ON_ERROR_STOP=1 --command $Sql
        if ($LASTEXITCODE -ne 0) {
            throw "PostgreSQL command failed with exit code $LASTEXITCODE"
        }
    } finally {
        $env:PGPASSWORD = $previousPassword
    }
}

$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identity)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Run this script from an elevated PowerShell session.'
}

if (-not (Test-Path -LiteralPath $ArchivePath -PathType Leaf)) {
    throw "PostgreSQL archive not found: $ArchivePath"
}
if (-not (Test-Path -LiteralPath $VcRedistPath -PathType Leaf)) {
    throw "Visual C++ Redistributable not found: $VcRedistPath"
}
$DataDirectory = [IO.Path]::GetFullPath($DataDirectory).TrimEnd('\')
$allowedDataRoot = [IO.Path]::GetFullPath('D:\Kirakara\data').TrimEnd('\')
if (-not $DataDirectory.StartsWith(
        $allowedDataRoot + '\',
        [StringComparison]::OrdinalIgnoreCase)) {
    throw "DataDirectory must remain below $allowedDataRoot."
}
if ($DatabaseName -notmatch '^[a-z][a-z0-9_]{2,62}$') {
    throw 'DatabaseName contains unsupported characters.'
}
if ($DatabaseUser -notmatch '^[a-z][a-z0-9_]{2,62}$') {
    throw 'DatabaseUser contains unsupported characters.'
}
if ($AdminUsername -notmatch '^[\p{L}\p{N}_.-]{1,64}$') {
    throw 'AdminUsername contains unsupported characters.'
}
if (Get-Service -Name $ServiceName -ErrorAction SilentlyContinue) {
    throw "Service $ServiceName already exists; refusing to replace an existing database."
}
$currentUserGrant = '*' + $identity.User.Value + ':(OI)(CI)F'
$currentUserFileGrant = '*' + $identity.User.Value + ':F'

$vcSignature = Get-AuthenticodeSignature -LiteralPath $VcRedistPath
if ($vcSignature.Status -ne [System.Management.Automation.SignatureStatus]::Valid -or
    $vcSignature.SignerCertificate.Subject -notlike '*Microsoft Corporation*') {
    throw 'The Visual C++ Redistributable does not have the expected valid Microsoft signature.'
}

$vcInstaller = Start-Process -FilePath $VcRedistPath `
    -ArgumentList '/install', '/quiet', '/norestart' `
    -Wait `
    -PassThru
if ($vcInstaller.ExitCode -notin 0, 1638, 3010) {
    throw "Visual C++ Redistributable failed with exit code $($vcInstaller.ExitCode)."
}

$postgresExecutable = Join-Path $InstallDirectory 'bin\postgres.exe'
if (-not (Test-Path -LiteralPath $postgresExecutable -PathType Leaf)) {
    $extractDirectory = Join-Path ([IO.Path]::GetTempPath()) ('kirakara-pg-' + [Guid]::NewGuid())
    New-Item -ItemType Directory -Path $extractDirectory -Force | Out-Null
    try {
        & tar.exe -xf $ArchivePath -C $extractDirectory
        if ($LASTEXITCODE -ne 0) {
            throw "PostgreSQL archive extraction failed with exit code $LASTEXITCODE"
        }
        $archiveRoot = Join-Path $extractDirectory 'pgsql'
        if (-not (Test-Path -LiteralPath (Join-Path $archiveRoot 'bin\postgres.exe') -PathType Leaf)) {
            throw 'The PostgreSQL archive does not contain the expected pgsql/bin/postgres.exe.'
        }
        if (Test-Path -LiteralPath $InstallDirectory) {
            $existingFiles = Get-ChildItem -LiteralPath $InstallDirectory -Force -ErrorAction SilentlyContinue
            if ($existingFiles.Count -gt 0) {
                throw "Install directory is not empty: $InstallDirectory"
            }
        } else {
            New-Item -ItemType Directory -Path $InstallDirectory -Force | Out-Null
        }
        Get-ChildItem -LiteralPath $archiveRoot -Force |
            Where-Object Name -NotIn 'pgAdmin 4', 'StackBuilder' |
            Copy-Item -Destination $InstallDirectory -Recurse -Force
    } finally {
        Remove-Item -LiteralPath $extractDirectory -Recurse -Force -ErrorAction SilentlyContinue
    }
}

New-Item -ItemType Directory -Path $DataDirectory -Force | Out-Null
$existingData = Get-ChildItem -LiteralPath $DataDirectory -Force -ErrorAction SilentlyContinue
if ($existingData.Count -gt 0) {
    throw "Data directory is not empty; refusing to replace existing data: $DataDirectory"
}
New-Item -ItemType Directory -Path $ConfigDirectory -Force | Out-Null
New-Item -ItemType Directory -Path (Join-Path $ConfigDirectory 'secrets') -Force | Out-Null

# Keep deployed credentials readable only by the local Administrators group and
# SYSTEM. SID-based grants work on localized Windows installations.
& icacls.exe $ConfigDirectory /inheritance:r /grant:r `
    '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' $currentUserGrant | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw 'Failed to restrict the configuration directory ACL.'
}

$postgresPassword = New-RandomSecret 'Pg!9'
$applicationPassword = New-RandomSecret 'Db!9'
$administratorPassword = New-RandomSecret 'Ad!9'
$secretsDirectory = Join-Path $ConfigDirectory 'secrets'
$postgresSecretPath = Join-Path $secretsDirectory 'postgres-superuser-password.txt'
$adminSecretPath = Join-Path $secretsDirectory 'initial-admin-password.txt'
$applicationConfigPath = Join-Path $ConfigDirectory 'application-production.yml'
Set-Content -LiteralPath $postgresSecretPath -Value $postgresPassword -Encoding ascii -NoNewline
Set-Content -LiteralPath $adminSecretPath -Value $administratorPassword -Encoding ascii -NoNewline
$passwordFile = Join-Path $env:TEMP ('kirakara-initdb-' + [Guid]::NewGuid() + '.txt')
$pgBin = Join-Path $InstallDirectory 'bin'
$initdb = Join-Path $pgBin 'initdb.exe'
$pgCtl = Join-Path $pgBin 'pg_ctl.exe'
$pgIsReady = Join-Path $pgBin 'pg_isready.exe'
$psql = Join-Path $pgBin 'psql.exe'

try {
    Set-Content -LiteralPath $passwordFile -Value $postgresPassword -Encoding ascii -NoNewline
    & icacls.exe $passwordFile /inheritance:r /grant:r `
        '*S-1-5-32-544:F' '*S-1-5-18:F' $currentUserFileGrant | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw 'Failed to restrict the temporary initdb password file ACL.'
    }

    & $initdb --pgdata $DataDirectory --username postgres --pwfile $passwordFile `
        --auth-host scram-sha-256 --auth-local scram-sha-256 --encoding UTF8 --locale C
    if ($LASTEXITCODE -ne 0) {
        throw "initdb failed with exit code $LASTEXITCODE"
    }
} finally {
    Remove-Item -LiteralPath $passwordFile -Force -ErrorAction SilentlyContinue
}

$postgresqlConfig = Join-Path $DataDirectory 'postgresql.conf'
$pgHbaConfig = Join-Path $DataDirectory 'pg_hba.conf'
Copy-Item -LiteralPath $postgresqlConfig -Destination ($postgresqlConfig + '.before-kirakara') -Force
Copy-Item -LiteralPath $pgHbaConfig -Destination ($pgHbaConfig + '.before-kirakara') -Force

@"

# Kirakara local-only database policy.
listen_addresses = '127.0.0.1'
password_encryption = 'scram-sha-256'
"@ | Add-Content -LiteralPath $postgresqlConfig -Encoding ascii

@"
# Kirakara local-only client policy.
host all all 127.0.0.1/32 scram-sha-256
host all all ::1/128 scram-sha-256
"@ | Set-Content -LiteralPath $pgHbaConfig -Encoding ascii

# NetworkService keeps PostgreSQL below LocalSystem privilege. It needs modify
# access only to its own data directory.
& icacls.exe $DataDirectory /inheritance:r /grant:r `
    '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' `
    '*S-1-5-20:(OI)(CI)M' $currentUserGrant | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw 'Failed to set the PostgreSQL data directory ACL.'
}

& $pgCtl register -N $ServiceName -D $DataDirectory `
    -S auto -U 'NT AUTHORITY\NetworkService'
if ($LASTEXITCODE -ne 0) {
    throw "PostgreSQL service registration failed with exit code $LASTEXITCODE"
}

Start-Service -Name $ServiceName
$ready = $false
for ($attempt = 0; $attempt -lt 30; $attempt++) {
    & $pgIsReady --host 127.0.0.1 --port 5432 --quiet
    if ($LASTEXITCODE -eq 0) {
        $ready = $true
        break
    }
    Start-Sleep -Seconds 1
}
if (-not $ready) {
    throw 'PostgreSQL did not become ready on 127.0.0.1:5432.'
}

Invoke-PostgresCommand -Psql $psql -Password $postgresPassword -Database postgres -Sql `
    "CREATE ROLE $DatabaseUser LOGIN PASSWORD '$applicationPassword'"
Invoke-PostgresCommand -Psql $psql -Password $postgresPassword -Database postgres -Sql `
    "CREATE DATABASE $DatabaseName OWNER $DatabaseUser"

@"
spring:
  datasource:
    url: jdbc:postgresql://127.0.0.1:5432/$DatabaseName
    username: $DatabaseUser
    password: "$applicationPassword"
    hikari:
      maximum-pool-size: 5
      minimum-idle: 1

server:
  address: 127.0.0.1
  port: 8080

kirakara:
  security:
    cookie-secure: true
    cookie-same-site: Lax
    bootstrap-admin:
      enabled: true
      username: $AdminUsername
      password: "$administratorPassword"
      display-name: $AdminUsername
  catalog-import:
    enabled: false
    source: ""
  publication:
    output-directory: D:/wwwroot/song.kirakara.moe
    auto-publish: true
    retry-on-startup: true
    ranking-limit: 100
  storage:
    local-root: D:/wwwroot/song.kirakara.moe/media
    local-upload-chunk-size: 64MB
    upload-session-ttl: 30m
    s3:
      access-key: ""
      secret-key: ""
"@ | Set-Content -LiteralPath $applicationConfigPath -Encoding ascii

& icacls.exe $ConfigDirectory /inheritance:r /grant:r `
    '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-18:(OI)(CI)F' $currentUserGrant | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw 'Failed to reapply the configuration directory ACL.'
}

Write-Host 'POSTGRESQL_INSTALL_SUCCESS'
Write-Host "Service: $ServiceName"
Write-Host 'Listener: 127.0.0.1:5432'
Write-Host "Application database: $DatabaseName"
Write-Host "Application configuration: $applicationConfigPath"
Write-Host "Initial administrator password file: $adminSecretPath"
