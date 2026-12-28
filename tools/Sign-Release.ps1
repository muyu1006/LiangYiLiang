#requires -Version 7
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $OutputDirectory,
    [string] $BuildTools = "$env:ANDROID_HOME/build-tools/36.0.0",
    [string] $KeyDirectory = "$HOME/.android/liangyiliang-release",
    [switch] $IncludeLegacyUpgrade
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$unsigned = (Resolve-Path "$root/app/build/outputs/apk/release/app-release-unsigned.apk").Path
$version = (Get-Content -Raw "$root/app/build.gradle.kts" | Select-String 'versionName = "([\d.]+)"').Matches[0].Groups[1].Value
$null = New-Item -ItemType Directory -Force -Path $OutputDirectory
$target = (Resolve-Path $OutputDirectory).Path
$signer = Join-Path $BuildTools 'apksigner.bat'
$ks = @('--ks', "$KeyDirectory/release.p12", '--ks-key-alias', 'liangyiliang', '--ks-pass', 'env:LYL_SIGNING_INPUT')
$common = @('--v4-signing-enabled', 'false', '--debuggable-apk-permitted', 'false')
& "$BuildTools/zipalign.exe" -c -P 16 4 $unsigned
if ($LASTEXITCODE) { throw 'Unexpected APK alignment' }
$metadata = & "$BuildTools/aapt2.exe" dump badging $unsigned
if ($LASTEXITCODE -or !$metadata[0].Contains("versionName='$version'") -or
    !$metadata[0].Contains("name='com.example.liangyiliang'")) { throw 'Rebuild the current release first' }

function Write-SignedApk([string]$Name, [string[]]$Options) {
    $file = Join-Path $target "量一量-v$version-$Name.apk"
    & $signer sign @common --out $file @Options $unsigned
    if ($LASTEXITCODE) { throw "Cannot sign $file" }
    & $signer verify --verbose --print-certs $file
    if ($LASTEXITCODE) { throw "Cannot verify $file" }
    Get-FileHash $file -Algorithm SHA256 | Format-List
}

if ($env:LYL_SIGNING_INPUT) { throw 'LYL_SIGNING_INPUT is reserved for the signing process' }
try {
    $secure = Get-Content "$KeyDirectory/password.dpapi" | ConvertTo-SecureString
    $env:LYL_SIGNING_INPUT = [Net.NetworkCredential]::new('', $secure).Password
    Write-SignedApk '正式版' $ks
    if ($IncludeLegacyUpgrade) {
        # Only for existing installations signed by the original local development certificate.
        $legacy = @('--rotation-min-sdk-version', '33', '--lineage', "$KeyDirectory/upgrade.lineage",
            '--ks', "$HOME/.android/debug.keystore", '--ks-key-alias', 'androiddebugkey',
            '--ks-pass', 'pass:android', '--next-signer') + $ks
        Write-SignedApk '旧版覆盖升级' $legacy
    }
} finally {
    Remove-Item Env:\LYL_SIGNING_INPUT -ErrorAction SilentlyContinue
    if ($secure) { $secure.Dispose() }
}
