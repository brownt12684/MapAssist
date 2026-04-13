param(
    [string]$Device = '192.168.1.239:5555',
    [string]$PackageName = 'com.mapassist.glasses',
    [string]$ActivityName = 'com.mapassist.glasses/.GlassesMainActivity',
    [ValidateSet('none', 'register-gps', 'clear-log')]
    [string]$Action = 'none',
    [int]$LaunchSettleSeconds = 8,
    [int]$TapDelaySeconds = 5
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$artifactsRoot = Join-Path $repoRoot 'artifacts'
$timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$runDir = Join-Path $artifactsRoot $timestamp
$apkPath = Join-Path $repoRoot 'glasses-app\build\outputs\apk\debug\glasses-app-debug.apk'
$javaHome = 'C:\Program Files\Android\Android Studio\jbr'

New-Item -ItemType Directory -Force -Path $runDir | Out-Null

$env:JAVA_HOME = $javaHome
$env:Path = "$javaHome\bin;$env:Path"

function Invoke-Adb {
    param([string[]]$Arguments)
    & adb -s $Device @Arguments
}

function Save-Screenshot {
    param([string]$Name)

    $remote = "/sdcard/$Name"
    $local = Join-Path $runDir $Name
    Invoke-Adb @('shell', 'screencap', '-p', $remote) | Out-Null
    Invoke-Adb @('pull', $remote, $local) | Out-Null
}

function Dismiss-TopOverlay {
    Invoke-Adb @('shell', 'input', 'swipe', '340', '52', '20', '52', '250') | Out-Null
}

function Start-Activity {
    param([string]$AutomationAction = '')

    $startArgs = @('shell', 'am', 'start', '-n', $ActivityName)
    if ($AutomationAction) {
        $startArgs += @('--es', 'automation_action', $AutomationAction)
    }
    Invoke-Adb $startArgs | Out-Null
}

Push-Location $repoRoot
try {
    .\gradlew.bat :glasses-app:assembleDebug

    Invoke-Adb @('logcat', '-c') | Out-Null
    Invoke-Adb @('install', '-r', $apkPath) | Out-Null
    Start-Activity

    Start-Sleep -Seconds $LaunchSettleSeconds
    Dismiss-TopOverlay
    Start-Sleep -Seconds 1
    Save-Screenshot -Name 'before-action.png'

    switch ($Action) {
        'register-gps' {
            Start-Activity -AutomationAction 'register-gps'
            Start-Sleep -Seconds $TapDelaySeconds
            Save-Screenshot -Name 'after-register-gps.png'
        }
        'clear-log' {
            Start-Activity -AutomationAction 'clear-log'
            Start-Sleep -Seconds $TapDelaySeconds
            Save-Screenshot -Name 'after-clear-log.png'
        }
    }

    $fullLogPath = Join-Path $runDir 'logcat-full.txt'
    $probeLogPath = Join-Path $runDir 'logcat-probe.txt'
    & adb -s $Device logcat -d -v time | Set-Content -Path $fullLogPath
    $probeMatches = Select-String -Path $fullLogPath -Pattern 'MapAssistProbe|gps_push|datatype|registerGPSInfo|unRegisterGPSInfo'
    if ($probeMatches) {
        $probeMatches | Set-Content -Path $probeLogPath
    } else {
        Set-Content -Path $probeLogPath -Value 'No probe matches found in logcat.'
    }

    Write-Output "Run directory: $runDir"
    Write-Output "Action: $Action"
    Write-Output "Logs: $fullLogPath"
    Write-Output "Probe log: $probeLogPath"
} finally {
    Pop-Location
}
