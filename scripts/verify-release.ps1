param(
    [Parameter(Mandatory = $true)]
    [string]$ApkDir,

    [string]$OutSumsFile = ""
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $ApkDir)) {
    throw "APK directory not found: $ApkDir"
}

$apks = Get-ChildItem -Path $ApkDir -Filter "*.apk" | Sort-Object Name
if ($apks.Count -eq 0) {
    throw "No APK files found in: $ApkDir"
}

# Locate apksigner from Android SDK build-tools
$sdkCandidates = @(
    $env:ANDROID_HOME,
    $env:ANDROID_SDK_ROOT,
    (Join-Path $env:LOCALAPPDATA "Android\Sdk")
) | Where-Object { $_ -and (Test-Path $_) }

$apksigner = $null
foreach ($sdk in $sdkCandidates) {
    $bt = Join-Path $sdk "build-tools"
    if (Test-Path $bt) {
        $latest = Get-ChildItem -Path $bt -Directory | Sort-Object Name -Descending | ForEach-Object {
            $exe = Join-Path $_.FullName "apksigner.bat"
            if (Test-Path $exe) { $exe }
        } | Select-Object -First 1
        if ($latest) {
            $apksigner = $latest
            break
        }
    }
}

$sumsLines = @()
$signerDigests = @{}

foreach ($apk in $apks) {
    $hash = (Get-FileHash -Path $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    $sumsLines += "$hash  $($apk.Name)"
    Write-Host "SHA256 $($apk.Name): $hash"

    if ($apksigner) {
        $output = & $apksigner verify --print-certs $apk.FullName 2>&1
        if ($LASTEXITCODE -ne 0) {
            throw "apksigner verification FAILED for $($apk.Name):`n$output"
        }
        $certLine = ($output | Select-String -Pattern "Signer #1 certificate SHA-256 digest:" | Select-Object -First 1)
        if ($certLine) {
            $digest = ($certLine.Line -split ":")[-1].Trim().ToLowerInvariant()
            $signerDigests[$digest] = $true
            Write-Host "SIGNER $($apk.Name): $digest"
        } else {
            Write-Warning "Could not parse signer SHA-256 digest for $($apk.Name)"
        }
    } else {
        Write-Warning "apksigner.bat not found; skipping signature verification for $($apk.Name)"
    }
}

if ($apksigner -and $signerDigests.Count -gt 1) {
    throw "ERROR: APKs in $ApkDir are signed with multiple different certificates!"
}

if (-not $OutSumsFile) {
    $OutSumsFile = Join-Path $ApkDir "SHA256SUMS.txt"
}
$sumsLines | Set-Content -Path $OutSumsFile -Encoding UTF8
Write-Host "Wrote checksums to: $OutSumsFile"
