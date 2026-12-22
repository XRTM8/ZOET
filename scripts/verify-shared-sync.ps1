param(
    [string]$ZoetRoot = "E:\PROJECTS\ZOET\android\app\src\main\java\com\otium\zoet",
    [string]$ZoetxRoot = "E:\PROJECTS\ZOETX\app\src\main\java\com\otium\zoet"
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

$drifted = @()
foreach ($rel in $sharedFiles) {
    $a = Join-Path $ZoetRoot $rel
    $b = Join-Path $ZoetxRoot $rel
    if (-not (Test-Path $a)) {
        Write-Warning "Missing in ZOET: $rel"
        $drifted += $rel
        continue
    }
    if (-not (Test-Path $b)) {
        Write-Warning "Missing in ZOETX: $rel"
        $drifted += $rel
        continue
    }
    $textA = (Get-Content $a -Raw) -replace "`r`n", "`n"
    $textB = (Get-Content $b -Raw) -replace "`r`n", "`n"
    if ($textA -ne $textB) {
        Write-Warning "DRIFTED: $rel"
        $drifted += $rel
    } else {
        Write-Host "SYNCED:  $rel"
    }
}

if ($drifted.Count -gt 0) {
    Write-Host "`nTotal drifted shared files: $($drifted.Count)" -ForegroundColor Yellow
    exit 1
}
Write-Host "`nAll shared files are in sync." -ForegroundColor Green
