<#
.SYNOPSIS
  Builds the single-file MELOFY Installation Wizard (MELOFY-Setup-<version>.exe)
  bundling the release APK and adb so a PC user can install MELOFY on a phone
  over USB without the Android SDK.

.EXAMPLE
  .\installer\build_wizard.ps1 -ApkPath app\build\outputs\apk\debug\app-debug.apk -Version 2.0.16
#>
param(
    [Parameter(Mandatory = $true)][string]$ApkPath,
    [string]$AdbDir = $(if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools' } else { '' }),
    [string]$Version,
    [string]$OutputDir = 'dist',
    [string]$Python = 'python',
    [switch]$Console,
    [switch]$SkipDeps
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function CheckExit([string]$What) {
    if ($LASTEXITCODE -ne 0) { throw "$What failed with exit code $LASTEXITCODE" }
}

$apkFull = (Resolve-Path $ApkPath).Path
if (-not $Version) {
    if ($apkFull -match 'MELOFY-debug-(.+)\.apk$') { $Version = $Matches[1] }
    else { $Version = 'dev' }
}
$adbExe = Join-Path $AdbDir 'adb.exe'
if (-not (Test-Path $adbExe)) { throw "adb.exe not found in '$AdbDir' (pass -AdbDir platform-tools)" }

# The wizard shows this exact version; generate it now so a frozen build can
# never disagree with the APK it bundles.
Set-Content -Path (Join-Path $PSScriptRoot '_version.py') -Value "APP_VERSION = '$Version'`n" -Encoding ascii

if (-not $SkipDeps) {
    & $Python -m pip install --quiet --upgrade pyinstaller customtkinter
    CheckExit 'pip install'
}

# Stage exactly what the wizard resolves at runtime: MELOFY.apk + adb\*.
$staging = Join-Path $PSScriptRoot 'staging'
if (Test-Path $staging) { Remove-Item $staging -Recurse -Force }
New-Item -ItemType Directory -Force -Path (Join-Path $staging 'adb') | Out-Null
Copy-Item $apkFull (Join-Path $staging 'MELOFY.apk')
Copy-Item (Join-Path $AdbDir 'adb.exe') (Join-Path $staging 'adb\adb.exe')
foreach ($dll in 'AdbWinApi.dll', 'AdbWinUsbApi.dll') {
    $dllPath = Join-Path $AdbDir $dll
    if (Test-Path $dllPath) { Copy-Item $dllPath (Join-Path $staging "adb\$dll") }
}

$name = "MELOFY-Setup-$Version"
$windowFlag = @('--windowed')
if ($Console) { $windowFlag = @() }
# Relative paths only: the repo path contains spaces, which breaks native
# argument quoting for --add-data values containing ';'.
Push-Location $root
try {
    & $Python -m PyInstaller --noconfirm --clean --onefile @windowFlag `
        --name $name --collect-all customtkinter `
        --add-data "installer\staging:." `
        --distpath $OutputDir --workpath 'installer\build' `
        'installer\melofy_wizard.py'
    CheckExit 'PyInstaller'
} finally {
    Pop-Location
}

$exe = Join-Path $OutputDir "$name.exe"
Write-Host "Built $exe ($((Get-Item $exe).Length) bytes)"
Write-Host "SHA-256: $((Get-FileHash $exe -Algorithm SHA256).Hash)"
