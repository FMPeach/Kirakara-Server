param(
    [string]$SourceUrl = 'http://127.0.0.1:8080/api/manage/openapi',
    [string]$OutputPath = ''
)

$ErrorActionPreference = 'Stop'

if ([string]::IsNullOrWhiteSpace($OutputPath)) {
    $repositoryRoot = Resolve-Path (Join-Path $PSScriptRoot '..\..')
    $OutputPath = Join-Path $repositoryRoot 'backend\openapi\kirakara-manage.openapi.json'
}

$outputDirectory = Split-Path -Parent $OutputPath
New-Item -ItemType Directory -Force -Path $outputDirectory | Out-Null
$temporaryPath = "$OutputPath.tmp"

try {
    Invoke-WebRequest -UseBasicParsing -Uri $SourceUrl -OutFile $temporaryPath
    $document = Get-Content -LiteralPath $temporaryPath -Raw | ConvertFrom-Json
    $document | ConvertTo-Json -Depth 100 | Set-Content -LiteralPath $OutputPath -Encoding utf8
}
finally {
    Remove-Item -LiteralPath $temporaryPath -Force -ErrorAction SilentlyContinue
}

Write-Output "OpenAPI contract written to $OutputPath"

