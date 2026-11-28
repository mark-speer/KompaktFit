param(
    [string]$AdbPath = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
)

$ErrorActionPreference = "Stop"

if (!(Test-Path $AdbPath)) {
    throw "ADB was not found at '$AdbPath'. Provide -AdbPath."
}

$devices = & $AdbPath devices
$connected = $devices | Where-Object { $_ -match '\sdevice$' }
if ($connected.Count -ne 1) {
    throw "Connect and authorize exactly one Mudita Kompakt before running this probe.`n$devices"
}

function Get-Prop {
    param([string]$Name)
    (& $AdbPath shell getprop $Name).Trim()
}

$properties = @(
    "ro.product.manufacturer",
    "ro.product.model",
    "ro.build.version.release",
    "ro.build.version.sdk",
    "ro.build.version.security_patch",
    "ro.product.cpu.abi",
    "ro.product.cpu.abilist64",
    "ro.product.cpu.abilist32",
    "ro.build.fingerprint"
)

$report = [ordered]@{
    capturedAtUtc = (Get-Date).ToUniversalTime().ToString("o")
    properties = [ordered]@{}
    features = (& $AdbPath shell pm list features) -split "`n"
}

foreach ($property in $properties) {
    $report.properties[$property] = Get-Prop $property
}

$packageId = "app.kompaktfit"
$report.packagePresent = [bool]((& $AdbPath shell pm list packages $packageId) -match $packageId)
$report.packagePath = (& $AdbPath shell pm path $packageId 2>$null)
$report.appOpsForegroundLocation = (& $AdbPath shell appops get $packageId android:foreground_service_location 2>$null)
$report.appOpsBackgroundLocation = (& $AdbPath shell appops get $packageId android:coarse_location 2>$null)

$output = Join-Path $PSScriptRoot "kompakt-probe-$((Get-Date).ToUniversalTime().ToString('yyyyMMddTHHmmssZ')).json"
$report | ConvertTo-Json -Depth 8 | Set-Content -Encoding UTF8 $output
Write-Host "Probe written to $output"
