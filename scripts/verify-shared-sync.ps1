param(
    [string]$ZoetRoot = "E:\PROJECTS\ZOET\android\app\src\main\java\com\otium\zoet",
    [string]$ZoetxRoot = "E:\PROJECTS\ZOETX\app\src\main\java\com\otium\zoet",
    [string]$ZoetMain = "E:\PROJECTS\ZOET\android\app\src\main",
    [string]$ZoetxMain = "E:\PROJECTS\ZOETX\app\src\main",
    [switch]$Sync
)

$ErrorActionPreference = "Stop"

$sharedFiles = @(
    "data\Models.kt",
    "data\ZoetRepository.kt",
    "data\ZoetDatabase.kt",
    "data\LocalStore.kt",
    "data\CrashLog.kt",
    "data\NetworkMonitor.kt",
    "data\OfflineCache.kt",
    "ui\ZoetViewModel.kt",
    "ui\components\OfflineBanner.kt",
    "ui\player\SubtitleController.kt",
    "ui\player\PlaybackRecovery.kt"
)

$sharedMainFiles = @(
    "java\com\krmzi\app\RustApi.kt"
)

$sharedBinaries = @(
    "jniLibs\arm64-v8a\libotium_core.so",
    "jniLibs\armeabi-v7a\libotium_core.so"
)

$drifted = @()

function Check-TextFile([string]$Label, [string]$Src, [string]$Dst) {
    if (-not (Test-Path $Src)) {
        Write-Warning "Missing in ZOET: $Label"
        $script:drifted += $Label
        return
    }
    if (-not (Test-Path $Dst)) {
        if ($Sync) {
            New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Dst) | Out-Null
            Copy-Item -LiteralPath $Src -Destination $Dst -Force
            Write-Host "COPIED:  $Label" -ForegroundColor Cyan
            return
        }
        Write-Warning "Missing in ZOETX: $Label"
        $script:drifted += $Label
        return
    }
    $textA = (Get-Content $Src -Raw) -replace "`r`n", "`n"
    $textB = (Get-Content $Dst -Raw) -replace "`r`n", "`n"
    if ($textA -ne $textB) {
        if ($Sync) {
            Copy-Item -LiteralPath $Src -Destination $Dst -Force
            Write-Host "SYNCED!: $Label (updated ZOETX from ZOET)" -ForegroundColor Cyan
            return
        }
        Write-Warning "DRIFTED: $Label"
        $script:drifted += $Label
    } else {
        Write-Host "SYNCED:  $Label"
    }
}

foreach ($rel in $sharedFiles) {
    Check-TextFile $rel (Join-Path $ZoetRoot $rel) (Join-Path $ZoetxRoot $rel)
}

foreach ($rel in $sharedMainFiles) {
    Check-TextFile $rel (Join-Path $ZoetMain $rel) (Join-Path $ZoetxMain $rel)
}

foreach ($rel in $sharedBinaries) {
    $a = Join-Path $ZoetMain $rel
    $b = Join-Path $ZoetxMain $rel
    if (-not (Test-Path $a)) {
        Write-Warning "Missing binary in ZOET: $rel"
        $drifted += $rel
        continue
    }
    if (-not (Test-Path $b)) {
        if ($Sync) {
            New-Item -ItemType Directory -Force -Path (Split-Path -Parent $b) | Out-Null
            Copy-Item -LiteralPath $a -Destination $b -Force
            Write-Host "COPIED:  $rel" -ForegroundColor Cyan
            continue
        }
        Write-Warning "Missing binary in ZOETX: $rel"
        $drifted += $rel
        continue
    }
    $hashA = (Get-FileHash -LiteralPath $a -Algorithm SHA256).Hash
    $hashB = (Get-FileHash -LiteralPath $b -Algorithm SHA256).Hash
    if ($hashA -ne $hashB) {
        if ($Sync) {
            Copy-Item -LiteralPath $a -Destination $b -Force
            Write-Host "SYNCED!: $rel (updated ZOETX from ZOET)" -ForegroundColor Cyan
            continue
        }
        Write-Warning "DRIFTED BIN: $rel"
        $drifted += $rel
    } else {
        Write-Host "SYNCED:  $rel (SHA-256 verified)"
    }
}

if ($drifted.Count -gt 0) {
    Write-Host "`nTotal drifted shared items: $($drifted.Count). Run with -Sync to copy from ZOET to ZOETX." -ForegroundColor Yellow
    exit 1
}
Write-Host "`nAll shared Kotlin files, RustApi.kt, and native libraries are in sync." -ForegroundColor Green
