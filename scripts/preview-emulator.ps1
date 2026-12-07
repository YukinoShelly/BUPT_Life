param(
    [switch]$Headless,
    [switch]$SkipBuild,
    [switch]$CaptureScreenshots,
    [int]$Port = 5556
)
$ErrorActionPreference = 'Stop'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$EmuWorkspace = Join-Path $RepoRoot 'build\android-emulator-env'
$Sdk = Join-Path $EmuWorkspace 'sdk'
$UserHome = Join-Path $EmuWorkspace 'android-user'
$AvdHome = Join-Path $UserHome 'avd'
$Device = 'BUPT_Life_QA_28'
$Emulator = Join-Path $Sdk 'emulator\emulator.exe'
$PlatformTools = 'C:\Program Files (x86)\Android\android-sdk\platform-tools'
$Adb = Join-Path $PlatformTools 'adb.exe'
$Serial = "emulator-$Port"
$Apk = Join-Path $RepoRoot 'android\app\build\outputs\apk\mock\debug\app-mock-debug.apk'
$Pkg = 'io.github.yukinoshelly.buptlife.mock'
$Activity = "$Pkg/io.github.yukinoshelly.buptlife.MainActivity"

if (!$SkipBuild) {
    & (Join-Path $PSScriptRoot 'build-and-test.ps1') -Tasks @(':app:assembleMockDebug')
}
if (!(Test-Path $Apk)) { throw "APK not found: $Apk" }
if (!(Test-Path $Emulator)) { throw "Emulator binary not found: $Emulator" }

$env:ANDROID_HOME = $Sdk
$env:ANDROID_SDK_ROOT = $Sdk
$env:ANDROID_USER_HOME = $UserHome
$env:ANDROID_EMULATOR_HOME = $UserHome
$env:ANDROID_AVD_HOME = $AvdHome
$env:PATH = "$PlatformTools;$env:PATH"

$ErrorActionPreference = 'Continue'
& $Adb start-server 2>&1 | Out-Null
$devices = & $Adb devices 2>$null
$existing = $devices | Where-Object { $_ -match "^$Serial\s+device" }
$proc = $null

if (!$existing) {
    Write-Host "Launching Android Emulator ($Device on $Serial, headless=$Headless)..."
    $logOut = Join-Path $EmuWorkspace 'preview-emu-out.log'
    $logErr = Join-Path $EmuWorkspace 'preview-emu-err.log'
    $args = @('-avd', $Device, '-port', "$Port", '-no-audio', '-no-boot-anim', '-no-snapshot', '-gpu', 'swiftshader_indirect', '-accel', 'on')
    if ($Headless) {
        $args += '-no-window'
        $proc = Start-Process -FilePath $Emulator -ArgumentList $args -WindowStyle Hidden -PassThru `
            -RedirectStandardOutput $logOut -RedirectStandardError $logErr
    } else {
        $proc = Start-Process -FilePath $Emulator -ArgumentList $args -PassThru
    }
    Write-Host "Emulator PID=$($proc.Id). Waiting for boot..."
} else {
    Write-Host "Reusing running emulator $Serial."
}

$booted = $false
for ($i = 0; $i -lt 45; $i++) {
    if ($proc -and $proc.HasExited) {
        Get-Content $logOut, $logErr -Tail 20 -ErrorAction SilentlyContinue
        throw "Emulator exited prematurely with code $($proc.ExitCode)."
    }
    $prop = & $Adb -s $Serial shell getprop sys.boot_completed 2>$null
    if ($LASTEXITCODE -eq 0 -and "$prop".Trim() -eq '1') {
        $booted = $true
        break
    }
    Start-Sleep -Seconds 3
}
if (!$booted) { throw "Timed out waiting for $Serial to boot." }
Start-Sleep -Seconds 2
Write-Host "$Serial boot completed!"

& $Adb -s $Serial shell input keyevent 224 2>$null | Out-Null
& $Adb -s $Serial shell wm dismiss-keyguard 2>$null | Out-Null

Write-Host "Installing $Apk ..."
& $Adb -s $Serial install -r -d $Apk
if ($LASTEXITCODE -ne 0) { throw "adb install failed" }

Write-Host "Launching BUPT Life v2 Preview..."
& $Adb -s $Serial shell am force-stop $Pkg 2>$null | Out-Null
& $Adb -s $Serial shell am start -W -n $Activity
if ($LASTEXITCODE -ne 0) { throw "Failed to launch MainActivity" }

if ($CaptureScreenshots) {
    $ShotDir = Join-Path $RepoRoot 'build\preview-screenshots'
    New-Item -ItemType Directory -Force -Path $ShotDir | Out-Null
    Start-Sleep -Seconds 5
    $tabs = @(
        @{ Name = '01-today'; X = 72; Y = 1480 },
        @{ Name = '02-timetable'; X = 216; Y = 1480 },
        @{ Name = '03-todo'; X = 360; Y = 1480 },
        @{ Name = '04-life'; X = 504; Y = 1480 },
        @{ Name = '05-me'; X = 648; Y = 1480 }
    )
    foreach ($t in $tabs) {
        if ($t.Name -ne '01-today') {
            & $Adb -s $Serial shell input tap $t.X $t.Y
            Start-Sleep -Seconds 3
        }
        $outPng = Join-Path $ShotDir "$($t.Name).png"
        & cmd /c "`"$Adb`" -s $Serial exec-out screencap -p > `"$outPng`""
        Write-Host "Captured $outPng"
    }
}

Write-Host "Done! BUPT Life v2 Preview is live on $Serial."
