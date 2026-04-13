$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$apkPath = Join-Path $repoRoot 'glasses-app\build\outputs\apk\debug\glasses-app-debug.apk'
$device = '192.168.1.239:5555'
$javaHome = 'C:\Program Files\Android\Android Studio\jbr'

$env:JAVA_HOME = $javaHome
$env:Path = "$javaHome\bin;$env:Path"

Push-Location $repoRoot
try {
    .\gradlew.bat :glasses-app:assembleDebug
    adb -s $device install -r $apkPath
    adb -s $device shell monkey -p com.mapassist.glasses -c android.intent.category.LAUNCHER 1 | Out-Null
    Write-Output "Deployed to $device"
    Write-Output "APK: $apkPath"
} finally {
    Pop-Location
}
