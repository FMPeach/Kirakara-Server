[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('Start', 'Restart', 'Status', 'ReloadNginx')]
    [string] $Action,

    [Parameter(Mandatory = $true)]
    [string] $RootPath,

    [string] $ManifestName = 'service-control.json',

    [ValidateRange(5, 300)]
    [int] $TimeoutSeconds = 30,

    [switch] $Elevated
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

function Test-IsAdministrator {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = [Security.Principal.WindowsPrincipal]::new($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Write-ControlEvent {
    param([string] $Message)

    $line = '[{0:yyyy-MM-dd HH:mm:ss}] [{1}] {2}' -f (Get-Date), $Action, $Message
    Write-Host $line

    try {
        $logDirectory = 'D:\WebServices\logs'
        New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
        Add-Content -LiteralPath (Join-Path $logDirectory 'service-control.log') `
            -Value $line `
            -Encoding utf8
    } catch {
        Write-Warning "Could not append the service-control log: $($_.Exception.Message)"
    }
}

function Wait-ServiceState {
    param(
        [System.ServiceProcess.ServiceController] $Service,
        [System.ServiceProcess.ServiceControllerStatus] $State
    )

    $Service.WaitForStatus($State, [TimeSpan]::FromSeconds($TimeoutSeconds))
    $Service.Refresh()
    if ($Service.Status -ne $State) {
        throw "Service $($Service.Name) did not reach state $State."
    }
}

function Invoke-HealthRequest {
    param([uri] $Uri)

    try {
        $response = Invoke-WebRequest `
            -Uri $Uri `
            -Method Get `
            -UseBasicParsing `
            -TimeoutSec 5
        return [int] $response.StatusCode
    } catch {
        if ($null -ne $_.Exception.Response) {
            return [int] $_.Exception.Response.StatusCode
        }
        return 0
    }
}

function ConvertTo-PowerShellLiteral {
    param([AllowEmptyString()][string] $Value)

    return "'" + $Value.Replace("'", "''") + "'"
}

function Invoke-ProcessAsSystem {
    param(
        [string] $FilePath,
        [string[]] $ArgumentList,
        [string] $WorkingDirectory
    )

    $operationId = [guid]::NewGuid().ToString('N')
    $taskName = "Kirakara-ServiceControl-$operationId"
    $resultDirectory = 'D:\WebServices\logs'
    $resultPath = Join-Path $resultDirectory "system-process-$operationId.result"
    New-Item -ItemType Directory -Path $resultDirectory -Force | Out-Null

    $fileLiteral = ConvertTo-PowerShellLiteral -Value $FilePath
    $workingDirectoryLiteral = ConvertTo-PowerShellLiteral -Value $WorkingDirectory
    $resultLiteral = ConvertTo-PowerShellLiteral -Value $resultPath
    $argumentLiterals = @(
        $ArgumentList | ForEach-Object {
            ConvertTo-PowerShellLiteral -Value $_
        }
    ) -join ', '

    $runnerScript = @"
`$ErrorActionPreference = 'Stop'
try {
    Set-Location -LiteralPath $workingDirectoryLiteral
    `$processArguments = @($argumentLiterals)
    & $fileLiteral @processArguments
    `$processExitCode = if (`$null -eq `$LASTEXITCODE) { 0 } else { [int] `$LASTEXITCODE }
    [IO.File]::WriteAllText($resultLiteral, [string] `$processExitCode)
    exit `$processExitCode
} catch {
    [IO.File]::WriteAllText($resultLiteral, 'ERROR: ' + `$_.Exception.Message)
    exit 1
}
"@
    $encodedRunner = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($runnerScript))
    $powerShellExecutable = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
    $action = New-ScheduledTaskAction `
        -Execute $powerShellExecutable `
        -Argument "-NoProfile -NonInteractive -ExecutionPolicy Bypass -EncodedCommand $encodedRunner"
    $principal = New-ScheduledTaskPrincipal `
        -UserId 'SYSTEM' `
        -LogonType ServiceAccount `
        -RunLevel Highest
    $settings = New-ScheduledTaskSettingsSet `
        -ExecutionTimeLimit ([TimeSpan]::FromSeconds($TimeoutSeconds))

    try {
        Register-ScheduledTask `
            -TaskName $taskName `
            -Action $action `
            -Principal $principal `
            -Settings $settings `
            -Force | Out-Null
        Start-ScheduledTask -TaskName $taskName

        $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
        while (-not (Test-Path -LiteralPath $resultPath -PathType Leaf) -and (Get-Date) -lt $deadline) {
            Start-Sleep -Milliseconds 250
        }
        if (-not (Test-Path -LiteralPath $resultPath -PathType Leaf)) {
            throw "System process did not complete within $TimeoutSeconds seconds."
        }

        $result = (Get-Content -LiteralPath $resultPath -Raw).Trim()
        if ($result -notmatch '^\d+$') {
            throw "System process failed: $result"
        }
        return [int] $result
    } finally {
        $task = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
        if ($null -ne $task) {
            if ($task.State -eq 'Running') {
                Stop-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
            }
            Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
        }
        Remove-Item -LiteralPath $resultPath -Force -ErrorAction SilentlyContinue
    }
}

$RootPath = [IO.Path]::GetFullPath($RootPath).TrimEnd('\')
if (-not (Test-Path -LiteralPath $RootPath -PathType Container)) {
    throw "Service root does not exist: $RootPath"
}
if ([IO.Path]::IsPathRooted($ManifestName) -or [IO.Path]::GetFileName($ManifestName) -ne $ManifestName) {
    throw 'ManifestName must be a file name without directory components.'
}

$requiresAdministrator = $Action -ne 'Status'
if ($requiresAdministrator -and -not (Test-IsAdministrator)) {
    if ($Elevated) {
        throw 'Administrator privileges are required.'
    }

    $arguments = @(
        '-NoProfile',
        '-ExecutionPolicy', 'Bypass',
        '-File', ('"{0}"' -f $PSCommandPath),
        '-Action', $Action,
        '-RootPath', ('"{0}"' -f $RootPath),
        '-ManifestName', $ManifestName,
        '-TimeoutSeconds', $TimeoutSeconds,
        '-Elevated'
    )

    try {
        $process = Start-Process `
            -FilePath 'powershell.exe' `
            -ArgumentList $arguments `
            -Verb RunAs `
            -WindowStyle Normal `
            -Wait `
            -PassThru
        exit $process.ExitCode
    } catch {
        Write-Error "Elevation was cancelled or failed: $($_.Exception.Message)"
        exit 1223
    }
}

$manifestPath = Join-Path $RootPath $ManifestName
if (-not (Test-Path -LiteralPath $manifestPath -PathType Leaf)) {
    throw "Service manifest does not exist: $manifestPath"
}

try {
    $manifest = Get-Content -LiteralPath $manifestPath -Raw | ConvertFrom-Json
} catch {
    throw "Service manifest is not valid JSON: $manifestPath"
}

if ($manifest.schemaVersion -ne 1) {
    throw "Unsupported service manifest schema: $($manifest.schemaVersion)"
}

$displayName = [string] $manifest.displayName
if ([string]::IsNullOrWhiteSpace($displayName)) {
    throw 'Service manifest displayName is required.'
}

$serviceNames = @($manifest.services)
$seenServices = @{}
foreach ($serviceNameValue in $serviceNames) {
    $serviceName = [string] $serviceNameValue
    if ($serviceName -notmatch '^[A-Za-z0-9_.-]+$') {
        throw "Invalid Windows service name in manifest: $serviceName"
    }
    if ($serviceName -match '(?i)^postgresql(?:-|$)') {
        throw "PostgreSQL must remain independently managed and cannot appear in this manifest: $serviceName"
    }
    if ($seenServices.ContainsKey($serviceName)) {
        throw "Duplicate Windows service in manifest: $serviceName"
    }
    $seenServices[$serviceName] = $true
}

# Resolve every configured service before changing any service state.
$services = @{}
foreach ($serviceName in $serviceNames) {
    $services[$serviceName] = Get-Service -Name $serviceName -ErrorAction Stop
}

$healthChecks = foreach ($healthCheckValue in @($manifest.healthChecks)) {
    if ($null -eq $healthCheckValue) {
        continue
    }

    $healthName = [string] $healthCheckValue.name
    $healthUrl = [string] $healthCheckValue.url
    $expectedStatus = [int] $healthCheckValue.expectedStatus
    $healthTimeout = [int] $healthCheckValue.timeoutSeconds
    if ([string]::IsNullOrWhiteSpace($healthName)) {
        throw 'Every health check requires a name.'
    }

    $healthUri = $null
    if (-not [uri]::TryCreate($healthUrl, [UriKind]::Absolute, [ref] $healthUri)) {
        throw "Health check URL is invalid: $healthUrl"
    }
    if ($healthUri.Scheme -ne 'http' -or $healthUri.Host -notin '127.0.0.1', 'localhost') {
        throw "Health checks must use local plain HTTP: $healthUrl"
    }
    if ($expectedStatus -lt 100 -or $expectedStatus -gt 599) {
        throw "Health check expectedStatus is invalid: $expectedStatus"
    }
    if ($healthTimeout -lt 5 -or $healthTimeout -gt 300) {
        throw "Health check timeoutSeconds must be between 5 and 300: $healthTimeout"
    }

    [pscustomobject]@{
        Name = $healthName
        Uri = $healthUri
        ExpectedStatus = $expectedStatus
        TimeoutSeconds = $healthTimeout
    }
}

if ($Action -eq 'Status') {
    Write-Host $displayName
    if ($serviceNames.Count -eq 0) {
        Write-Host 'No Windows services are configured.'
    } else {
        $serviceNames |
            ForEach-Object {
                $service = $services[$_]
                $service.Refresh()
                [pscustomobject]@{
                    Name = $service.Name
                    Status = $service.Status
                    StartType = $service.StartType
                }
            } |
            Format-Table -AutoSize
    }
    foreach ($healthCheck in $healthChecks) {
        $statusCode = Invoke-HealthRequest -Uri $healthCheck.Uri
        Write-Host "Health $($healthCheck.Name): status=$statusCode expected=$($healthCheck.ExpectedStatus)"
    }
    exit 0
}

if ($Action -eq 'ReloadNginx') {
    if ($null -eq $manifest.nginx) {
        throw 'This service manifest has no NGINX reload configuration.'
    }

    $nginxServiceName = [string] $manifest.nginx.service
    if (-not $services.ContainsKey($nginxServiceName)) {
        throw 'The configured NGINX service must also appear in services.'
    }

    $nginxRoot = [IO.Path]::GetFullPath([string] $manifest.nginx.root).TrimEnd('\')
    $nginxExecutable = Join-Path $nginxRoot 'nginx.exe'
    $nginxConfig = [string] $manifest.nginx.config
    if (-not (Test-Path -LiteralPath $nginxExecutable -PathType Leaf)) {
        throw "NGINX executable does not exist: $nginxExecutable"
    }
    if ([IO.Path]::IsPathRooted($nginxConfig) -or $nginxConfig -match '(^|[\\/])\.\.([\\/]|$)') {
        throw 'NGINX config must be a relative path below the NGINX root.'
    }

    $nginxService = $services[$nginxServiceName]
    $nginxService.Refresh()
    if ($nginxService.Status -ne [System.ServiceProcess.ServiceControllerStatus]::Running) {
        throw "NGINX service is not running: $nginxServiceName"
    }

    Write-ControlEvent "Validating NGINX configuration for $displayName."
    & $nginxExecutable -p $nginxRoot -t -c $nginxConfig
    if ($LASTEXITCODE -ne 0) {
        throw "NGINX configuration validation failed with exit code $LASTEXITCODE."
    }

    Write-ControlEvent "Reloading NGINX service $nginxServiceName as LocalSystem."
    $reloadExitCode = Invoke-ProcessAsSystem `
        -FilePath $nginxExecutable `
        -ArgumentList @('-p', $nginxRoot, '-c', $nginxConfig, '-s', 'reload') `
        -WorkingDirectory $nginxRoot
    if ($reloadExitCode -ne 0) {
        throw "NGINX reload failed with exit code $reloadExitCode."
    }

    Start-Sleep -Milliseconds 750
    $nginxService.Refresh()
    if ($nginxService.Status -ne [System.ServiceProcess.ServiceControllerStatus]::Running) {
        throw "NGINX service stopped after reload: $nginxServiceName"
    }

    Write-ControlEvent "NGINX reload completed for $displayName."
    exit 0
}

foreach ($serviceName in $serviceNames) {
    $service = $services[$serviceName]
    $service.Refresh()

    if ($Action -eq 'Start') {
        if ($service.Status -eq [System.ServiceProcess.ServiceControllerStatus]::Running) {
            Write-ControlEvent "Service $serviceName is already running."
            continue
        }

        Write-ControlEvent "Starting service $serviceName."
        Start-Service -Name $serviceName
        Wait-ServiceState -Service $service -State Running
        Write-ControlEvent "Service $serviceName is running."
        continue
    }

    if ($service.Status -eq [System.ServiceProcess.ServiceControllerStatus]::Running) {
        Write-ControlEvent "Restarting service $serviceName."
        Restart-Service -Name $serviceName -Force
    } else {
        Write-ControlEvent "Service $serviceName is stopped; starting it instead."
        Start-Service -Name $serviceName
    }
    Wait-ServiceState -Service $service -State Running
    Write-ControlEvent "Service $serviceName is running."
}

foreach ($healthCheck in $healthChecks) {
    $deadline = (Get-Date).AddSeconds($healthCheck.TimeoutSeconds)
    $statusCode = 0
    do {
        $statusCode = Invoke-HealthRequest -Uri $healthCheck.Uri
        if ($statusCode -eq $healthCheck.ExpectedStatus) {
            break
        }
        Start-Sleep -Seconds 1
    } while ((Get-Date) -lt $deadline)

    if ($statusCode -ne $healthCheck.ExpectedStatus) {
        throw "Health check $($healthCheck.Name) failed: status=$statusCode expected=$($healthCheck.ExpectedStatus)"
    }
    Write-ControlEvent "Health check $($healthCheck.Name) passed with status $statusCode."
}

Write-ControlEvent "$Action completed for $displayName."
