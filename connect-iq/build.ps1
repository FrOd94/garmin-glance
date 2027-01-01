param(
    [string]$Device = "fenix847mm"
)

$ErrorActionPreference = "Stop"
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$sdkRoot = "C:\Users\user\AppData\Roaming\Garmin\ConnectIQ\Sdks\connectiq-sdk-win-9.3.1-2026-12-07-7ab200325"
$monkeyc = Join-Path $sdkRoot "bin\monkeyc.bat"
$jungle = Join-Path $scriptDir "monkey.jungle"
$keyPath = Join-Path $scriptDir "keys\developer_key.der"
$buildDir = Join-Path $scriptDir "build"

if (-not (Test-Path $buildDir)) { New-Item -ItemType Directory -Path $buildDir -Force | Out-Null }
if (-not (Test-Path $keyPath)) { throw "Missing signing key at $keyPath" }

$prgOut = Join-Path $buildDir "GarminGlanceBridge-$Device.prg"
$iqOut = Join-Path $buildDir "GarminGlanceBridge.iq"

Write-Host "Building PRG for $Device..."
& $monkeyc -f $jungle -o $prgOut -d $Device -y $keyPath -w --disable-api-has-check-removal
if ($LASTEXITCODE -ne 0) { throw "PRG build failed" }

Write-Host "Exporting IQ package..."
& $monkeyc -f $jungle -o $iqOut -e -y $keyPath -r -w --disable-api-has-check-removal
if ($LASTEXITCODE -ne 0) { throw "IQ export failed" }

Write-Host "Done!"
Write-Host "  PRG: $prgOut"
Write-Host "  IQ:  $iqOut"
