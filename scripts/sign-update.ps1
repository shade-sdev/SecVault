<#
.SYNOPSIS
    Signs update.json so the SecVault updater accepts the release it points to.

.DESCRIPTION
    Signs "Version`nDownloadUrl`nSha256" with the ECDSA P-256 release key and writes the signature to the
    "Signature" field. The updater has the matching public key built in and refuses unsigned or altered files.

    CI runs this on every release with the key from the UPDATE_SIGNING_KEY repository secret. Run it by hand
    only to re-sign update.json yourself. Anyone who has the key can publish an update, so keep it only in
    that secret and an offline backup.

.EXAMPLE
    pwsh scripts/sign-update.ps1
    pwsh scripts/sign-update.ps1 -KeyPath D:\keys\update-signing-key.pem
#>
param(
    [string]$UpdateJson = (Join-Path $PSScriptRoot '..\update.json'),
    [string]$KeyPath = (Join-Path $env:USERPROFILE '.secvault-release\update-signing-key.pem')
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path $KeyPath)) { throw "Signing key not found: $KeyPath" }

$info = Get-Content $UpdateJson -Raw | ConvertFrom-Json
foreach ($field in 'Version', 'DownloadUrl', 'Sha256') {
    if ([string]::IsNullOrWhiteSpace($info.$field)) { throw "update.json is missing '$field'." }
}

$payload = [System.Text.Encoding]::UTF8.GetBytes("$($info.Version)`n$($info.DownloadUrl)`n$($info.Sha256)")

$ecdsa = [System.Security.Cryptography.ECDsa]::Create()
try {
    $ecdsa.ImportFromPem((Get-Content $KeyPath -Raw))
    $signature = [Convert]::ToBase64String($ecdsa.SignData($payload, [System.Security.Cryptography.HashAlgorithmName]::SHA256))
} finally {
    $ecdsa.Dispose()
}

$ordered = [ordered]@{
    Version     = $info.Version
    DownloadUrl = $info.DownloadUrl
    Sha256      = $info.Sha256
    Signature   = $signature
}
($ordered | ConvertTo-Json) + "`n" | Set-Content -Path $UpdateJson -NoNewline -Encoding utf8NoBOM

Write-Host "Signed $UpdateJson for version $($info.Version)."
