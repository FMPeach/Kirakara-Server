[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $BundlePath,

    [string] $DestinationDirectory = 'D:\WebServices\nginx\conf\ssl',

    [string] $OpenSslPath = 'C:\Program Files\Git\usr\bin\openssl.exe',

    [string[]] $RequiredDnsNames = @(
        'bg.kirakara.moe',
        'song.kirakara.moe'
    ),

    [switch] $RemoveSource
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $BundlePath -PathType Leaf)) {
    throw "Certificate bundle does not exist: $BundlePath"
}

if (-not (Test-Path -LiteralPath $OpenSslPath -PathType Leaf)) {
    throw "OpenSSL does not exist: $OpenSslPath"
}

$bundle = [System.IO.File]::ReadAllText($BundlePath)
$certificateMatches = [regex]::Matches(
    $bundle,
    '(?s)-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----'
)
$privateKeyMatches = [regex]::Matches(
    $bundle,
    '(?s)-----BEGIN (?<kind>(?:(?:RSA|EC|ENCRYPTED) )?PRIVATE KEY)-----.*?-----END \k<kind>-----'
)

if ($certificateMatches.Count -lt 1) {
    throw 'The bundle contains no PEM certificate.'
}

if ($privateKeyMatches.Count -ne 1) {
    throw "The bundle must contain exactly one PEM private key; found $($privateKeyMatches.Count)."
}

New-Item -ItemType Directory -Path $DestinationDirectory -Force | Out-Null
& icacls.exe $DestinationDirectory /inheritance:r /grant:r `
    '*S-1-5-18:(OI)(CI)F' '*S-1-5-32-544:(OI)(CI)F' | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw 'Could not protect the certificate directory ACL.'
}

$certificatePath = Join-Path $DestinationDirectory 'kirakara.fullchain.pem'
$privateKeyPath = Join-Path $DestinationDirectory 'kirakara.key.pem'
$certificateCandidate = "$certificatePath.new"
$privateKeyCandidate = "$privateKeyPath.new"
$certificateBackup = "$certificatePath.before-install"
$privateKeyBackup = "$privateKeyPath.before-install"
$hadCertificate = Test-Path -LiteralPath $certificatePath
$hadPrivateKey = Test-Path -LiteralPath $privateKeyPath
$replacementStarted = $false
$installSucceeded = $false

$certificateText = ($certificateMatches | ForEach-Object Value) -join "`r`n"
$certificateText += "`r`n"
$privateKeyText = $privateKeyMatches[0].Value + "`r`n"

try {
    [System.IO.File]::WriteAllText(
        $certificateCandidate,
        $certificateText,
        [System.Text.Encoding]::ASCII
    )
    [System.IO.File]::WriteAllText(
        $privateKeyCandidate,
        $privateKeyText,
        [System.Text.Encoding]::ASCII
    )

    & $OpenSslPath x509 -in $certificateCandidate -noout | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw 'OpenSSL could not parse the leaf certificate.'
    }

    $purposeOutput = @(& $OpenSslPath x509 -in $certificateCandidate -noout -purpose 2>&1)
    if (
        $LASTEXITCODE -ne 0 -or
        ($purposeOutput -join "`n") -notmatch '(?im)^SSL server\s*:\s*Yes\s*$'
    ) {
        throw 'The certificate is not valid for TLS Web Server Authentication.'
    }

    foreach ($dnsName in $RequiredDnsNames) {
        & $OpenSslPath x509 -in $certificateCandidate -noout -checkhost $dnsName | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "The certificate does not cover required DNS name: $dnsName"
        }
    }

    & $OpenSslPath pkey -in $privateKeyCandidate -passin 'pass:' -check -noout
    if ($LASTEXITCODE -ne 0) {
        throw 'OpenSSL could not parse the private key. Encrypted keys are not supported by this installer.'
    }

    $certificatePublicKey = Join-Path $DestinationDirectory 'certificate-public-key.tmp'
    $privatePublicKey = Join-Path $DestinationDirectory 'private-public-key.tmp'

    & $OpenSslPath x509 -in $certificateCandidate -pubkey -noout -out $certificatePublicKey
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not derive the certificate public key.'
    }

    & $OpenSslPath pkey -in $privateKeyCandidate -passin 'pass:' -pubout -out $privatePublicKey
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not derive the private-key public key.'
    }

    $certificatePublicKeyHash = (Get-FileHash -LiteralPath $certificatePublicKey -Algorithm SHA256).Hash
    $privatePublicKeyHash = (Get-FileHash -LiteralPath $privatePublicKey -Algorithm SHA256).Hash
    if ($certificatePublicKeyHash -ne $privatePublicKeyHash) {
        throw 'The certificate and private key do not match.'
    }

    & $OpenSslPath x509 -in $certificateCandidate -noout -subject -issuer -startdate -enddate -ext subjectAltName
    if ($LASTEXITCODE -ne 0) {
        throw 'Could not display certificate metadata.'
    }

    if ($hadCertificate) {
        Copy-Item -LiteralPath $certificatePath -Destination $certificateBackup -Force
    }
    if ($hadPrivateKey) {
        Copy-Item -LiteralPath $privateKeyPath -Destination $privateKeyBackup -Force
    }

    $replacementStarted = $true
    Move-Item -LiteralPath $certificateCandidate -Destination $certificatePath -Force
    Move-Item -LiteralPath $privateKeyCandidate -Destination $privateKeyPath -Force

    foreach ($path in @($certificatePath, $privateKeyPath)) {
        $acl = Get-Acl -LiteralPath $path
        $acl.SetAccessRuleProtection($true, $false)
        foreach ($rule in @($acl.Access)) {
            [void] $acl.RemoveAccessRuleSpecific($rule)
        }

        foreach ($sidValue in @('S-1-5-18', 'S-1-5-32-544')) {
            $sid = [System.Security.Principal.SecurityIdentifier]::new($sidValue)
            $rule = [System.Security.AccessControl.FileSystemAccessRule]::new(
                $sid,
                [System.Security.AccessControl.FileSystemRights]::FullControl,
                [System.Security.AccessControl.AccessControlType]::Allow
            )
            [void] $acl.AddAccessRule($rule)
        }

        Set-Acl -LiteralPath $path -AclObject $acl
    }

    if ($RemoveSource) {
        Remove-Item -LiteralPath $BundlePath -Force
        Write-Host 'Uploaded source bundle removed.'
    }
    $installSucceeded = $true

    Write-Host "CERTIFICATE_INSTALL_OK certificates=$($certificateMatches.Count) keyMatch=true"
    Write-Host "Certificate: $certificatePath"
    Write-Host "Private key: $privateKeyPath"
} catch {
    if ($replacementStarted) {
        if ($hadCertificate -and (Test-Path -LiteralPath $certificateBackup)) {
            Copy-Item -LiteralPath $certificateBackup -Destination $certificatePath -Force
        } elseif (-not $hadCertificate) {
            Remove-Item -LiteralPath $certificatePath -Force -ErrorAction SilentlyContinue
        }

        if ($hadPrivateKey -and (Test-Path -LiteralPath $privateKeyBackup)) {
            Copy-Item -LiteralPath $privateKeyBackup -Destination $privateKeyPath -Force
        } elseif (-not $hadPrivateKey) {
            Remove-Item -LiteralPath $privateKeyPath -Force -ErrorAction SilentlyContinue
        }
    }
    throw
} finally {
    Remove-Item -LiteralPath $certificateCandidate -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $privateKeyCandidate -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath (Join-Path $DestinationDirectory 'certificate-public-key.tmp') -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath (Join-Path $DestinationDirectory 'private-public-key.tmp') -Force -ErrorAction SilentlyContinue
    if ($installSucceeded) {
        Remove-Item -LiteralPath $certificateBackup -Force -ErrorAction SilentlyContinue
        Remove-Item -LiteralPath $privateKeyBackup -Force -ErrorAction SilentlyContinue
    }
    $bundle = $null
    $certificateText = $null
    $privateKeyText = $null
}
