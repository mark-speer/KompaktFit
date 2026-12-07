param(
    [string]$AdbPath = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
    [string]$ApkPath = ""
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($ApkPath)) {
    $updateOutputDirectory = "$PSScriptRoot\..\app\build\outputs\apk\update"
    $matchingApks = @(Get-ChildItem $updateOutputDirectory -Filter "KompaktFit-*-update.apk" -File -ErrorAction SilentlyContinue)
    if ($matchingApks.Count -ne 1) {
        throw "Expected one KompaktFit update APK in '$updateOutputDirectory', but found $($matchingApks.Count). Run .\gradlew.bat assembleUpdate or pass -ApkPath explicitly."
    }
    $ApkPath = $matchingApks[0].FullName
}

if (!(Test-Path $AdbPath)) {
    throw "ADB was not found at '$AdbPath'."
}
if (!(Test-Path $ApkPath)) {
    throw "Update APK was not found. Run .\gradlew.bat assembleUpdate first."
}

$devices = & $AdbPath devices
if (($devices | Where-Object { $_ -match '\sdevice$' }).Count -ne 1) {
    throw "Connect and authorize exactly one Mudita Kompakt before installing."
}

$packageId = "app.kompaktfit"
$installed = (& $AdbPath shell dumpsys package $packageId 2>$null) -join "`n"
if ($installed -match "Package \[$packageId\]") {
    Write-Host "Existing installation found. Installing as an in-place update..."
} else {
    Write-Host "No existing installation found. Installing normally..."
}

& $AdbPath install -r $ApkPath
if ($LASTEXITCODE -ne 0) {
    throw "Android rejected the update. Do not uninstall yet. Save a portable backup and check the signing certificate."
}

& $AdbPath shell monkey -p $packageId -c android.intent.category.LAUNCHER 1 | Out-Null
Write-Host "KompaktFit updated without uninstalling."
