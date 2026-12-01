$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path $PSScriptRoot -Parent
$manifestPath = Join-Path $projectRoot 'rust/otium-ui/Cargo.toml'

$localToolRoot = "E:\PROJECTS\ARGON\release\update-tools"
$hasWasmTarget = $false
if (Get-Command rustup -ErrorAction SilentlyContinue) {
    $installedTargets = (& rustup target list --installed 2>$null) -join "`n"
    if ($installedTargets -match 'wasm32-unknown-unknown') {
        $hasWasmTarget = $true
    }
}
if (-not $hasWasmTarget -and (Test-Path "$localToolRoot\cargo\bin\cargo.exe")) {
    $env:RUSTUP_HOME = "$localToolRoot\rustup"
    $env:CARGO_HOME = "$localToolRoot\cargo"
    $env:PATH = "$localToolRoot\mingw64\bin;$localToolRoot\cargo\bin;$env:PATH"
} elseif (Test-Path "$localToolRoot\cargo\bin\wasm-bindgen.exe") {
    if (-not (Get-Command wasm-bindgen -ErrorAction SilentlyContinue)) {
        $env:PATH = "$localToolRoot\cargo\bin;$env:PATH"
    }
}

$cargoToml = Get-Content -Path $manifestPath -Raw -Encoding UTF8
$verMatch = [regex]::Match($cargoToml, 'version\s*=\s*"([^"]+)"')
$uiVersion = if ($verMatch.Success) { $verMatch.Groups[1].Value } else { '4.0.0' }
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

$indexPath = Join-Path $projectRoot 'public/index.html'
$indexText = Get-Content -Path $indexPath -Raw -Encoding UTF8
$indexUpdated = [regex]::Replace($indexText, '(\?v=)[0-9]+\.[0-9]+\.[0-9]+', "`${1}$uiVersion")
if ($indexUpdated -ne $indexText) {
    [System.IO.File]::WriteAllText($indexPath, $indexUpdated, $utf8NoBom)
}

$swPath = Join-Path $projectRoot 'public/sw.js'
$swText = Get-Content -Path $swPath -Raw -Encoding UTF8
$swUpdated = [regex]::Replace($swText, "const CACHE='zoet-shell-[^']+';", "const CACHE='zoet-shell-$uiVersion';")
$swUpdated = [regex]::Replace($swUpdated, '(\?v=)[0-9]+\.[0-9]+\.[0-9]+', "`${1}$uiVersion")
if ($swUpdated -ne $swText) {
    [System.IO.File]::WriteAllText($swPath, $swUpdated, $utf8NoBom)
}

Push-Location $projectRoot
try {
    cargo build --manifest-path $manifestPath --target wasm32-unknown-unknown --release --locked
    if ($LASTEXITCODE -ne 0) { throw 'Rust UI compilation failed' }
    $wasmPath = Join-Path $projectRoot 'rust/otium-ui/target/wasm32-unknown-unknown/release/otium_ui.wasm'
    $outputPath = Join-Path $projectRoot 'public/wasm'
    wasm-bindgen $wasmPath --out-dir $outputPath --target web --no-typescript
    if ($LASTEXITCODE -ne 0) { throw 'WebAssembly binding generation failed' }
    $assetPath = Join-Path $projectRoot 'android/app/src/main/assets/public'
    if (Test-Path $assetPath) { Remove-Item -Path $assetPath -Recurse -Force }
    New-Item -ItemType Directory -Path $assetPath | Out-Null
    Copy-Item -Path (Join-Path $projectRoot 'public/*') -Destination $assetPath -Recurse -Force
    Write-Output "Rust UI ($uiVersion) built and Android assets synchronized."
} finally { Pop-Location }
