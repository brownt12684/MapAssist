param(
    [string]$PhoneDevice = '192.168.68.55:5555',
    [string]$GlassesDevice = '192.168.68.59:5555',
    [ValidateSet('ble-connect-only', 'ble-probe', 'ble-probe-nav')]
    [string]$Action = 'ble-probe-nav',
    [int]$SettleSeconds = 16,
    [switch]$DisableGlassesWifi
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$artifactsRoot = Join-Path $repoRoot 'artifacts'
$timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$runDir = Join-Path $artifactsRoot $timestamp
$javaHome = 'C:\Program Files\Android\Android Studio\jbr'
$phoneApk = Join-Path $repoRoot 'phone-app\build\outputs\apk\debug\phone-app-debug.apk'
$glassesApk = Join-Path $repoRoot 'glasses-app\build\outputs\apk\debug\glasses-app-debug.apk'
$bootstrapPath = Join-Path $repoRoot 'bootstrap.runtime.json'

New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$env:JAVA_HOME = $javaHome
$env:Path = "$javaHome\bin;$env:Path"

function Invoke-PhoneAdb {
    param([string[]]$Arguments)
    & adb -s $PhoneDevice @Arguments
}

function Invoke-GlassesAdb {
    param([string[]]$Arguments)
    & adb -s $GlassesDevice @Arguments
}

Push-Location $repoRoot
try {
    .\gradlew.bat :phone-app:assembleDebug :glasses-app:assembleDebug

    Invoke-PhoneAdb @('logcat', '-c') | Out-Null
    Invoke-GlassesAdb @('logcat', '-c') | Out-Null

    Invoke-PhoneAdb @('install', '-r', $phoneApk) | Out-Null
    Invoke-GlassesAdb @('install', '-r', $glassesApk) | Out-Null

    Invoke-PhoneAdb @('shell', 'pm', 'grant', 'com.mapassist.phone', 'android.permission.BLUETOOTH_SCAN') | Out-Null
    Invoke-PhoneAdb @('shell', 'pm', 'grant', 'com.mapassist.phone', 'android.permission.BLUETOOTH_CONNECT') | Out-Null
    Invoke-PhoneAdb @('shell', 'pm', 'grant', 'com.mapassist.phone', 'android.permission.ACCESS_FINE_LOCATION') | Out-Null

    Invoke-GlassesAdb @('push', $bootstrapPath, '/sdcard/Android/media/com.mapassist.glasses/bootstrap.json') | Out-Null

    if ($DisableGlassesWifi) {
        Invoke-GlassesAdb @('shell', 'svc', 'wifi', 'disable') | Out-Null
    }

    Invoke-GlassesAdb @('shell', 'am', 'start', '-n', 'com.mapassist.glasses/.GlassesMainActivity') | Out-Null
    Invoke-PhoneAdb @('shell', 'am', 'start', '-n', 'com.mapassist.phone/.PhoneMainActivity', '--es', 'automation_action', $Action) | Out-Null

    Start-Sleep -Seconds $SettleSeconds

    & adb -s $PhoneDevice logcat -d -v time | Set-Content -Path (Join-Path $runDir 'phone-logcat.txt')
    & adb -s $GlassesDevice logcat -d -v time | Set-Content -Path (Join-Path $runDir 'glasses-logcat.txt')

    $phoneProbe = Select-String -Path (Join-Path $runDir 'phone-logcat.txt') -Pattern 'MapAssistBle|BLE |Mercury|BluetoothGatt|RayNeo'
    if ($phoneProbe) {
        $phoneProbe | Set-Content -Path (Join-Path $runDir 'phone-probe.txt')
    }

    $glassesProbe = Select-String -Path (Join-Path $runDir 'glasses-logcat.txt') -Pattern 'MapAssistProbe|Mercury|BleServerV2|camera_config|mix_record|service.data|general.status|nav'
    if ($glassesProbe) {
        $glassesProbe | Set-Content -Path (Join-Path $runDir 'glasses-probe.txt')
    }

    Write-Output "Run directory: $runDir"
} finally {
    Pop-Location
}
