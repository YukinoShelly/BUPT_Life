param(
    [string[]]$Tasks = @('assemblePreview'),
    [string]$CacheRoot = 'D:\BUPT_Life_Cache\gradle'
)
$ErrorActionPreference = 'Stop'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$AndroidDir = Join-Path $RepoRoot 'android'

$Jdk = @($env:JAVA_HOME, 'C:\Program Files\Android\openjdk\jdk-21.0.8') |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'bin\java.exe')) } | Select-Object -First 1
if (!$Jdk) { throw 'JDK 17/21 not found. Set JAVA_HOME.' }

$Sdk = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT,
    'C:\Program Files (x86)\Android\android-sdk',
    (Join-Path $env:LOCALAPPDATA 'Android\Sdk')) |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'platforms')) } | Select-Object -First 1
if (!$Sdk) { throw 'Android SDK not found. Set ANDROID_HOME.' }

$GradleUserHome = Join-Path $CacheRoot 'user-home'
New-Item -ItemType Directory -Force -Path $GradleUserHome | Out-Null

$env:JAVA_HOME = $Jdk
$env:ANDROID_HOME = $Sdk
$env:ANDROID_SDK_ROOT = $Sdk
$env:GRADLE_USER_HOME = $GradleUserHome
$env:PATH = "$(Join-Path $Jdk 'bin');$(Join-Path $Sdk 'platform-tools');$env:PATH"

$ProxyArgs = @()
$Inet = Get-ItemProperty -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings' -ErrorAction SilentlyContinue
if ($Inet -and $Inet.ProxyEnable -eq 1 -and $Inet.ProxyServer -match '^([^:]+):(\d+)$') {
    $h = $Matches[1]; $p = $Matches[2]
    $ProxyArgs += @("-Dhttp.proxyHost=$h", "-Dhttp.proxyPort=$p", "-Dhttps.proxyHost=$h", "-Dhttps.proxyPort=$p")
    Write-Host "Proxy            : ${h}:${p}"
}

$LocalProps = Join-Path $AndroidDir 'local.properties'
$EscapedSdk = $Sdk.Replace('\', '\\').Replace(':', '\:')
"sdk.dir=$EscapedSdk" | Set-Content -LiteralPath $LocalProps -Encoding ascii

$Gradlew = Join-Path $AndroidDir 'gradlew.bat'
if (!(Test-Path $Gradlew)) {
    throw "Gradle wrapper missing. Run scripts\setup-gradle.ps1 first."
}

Write-Host "JDK              : $Jdk"
Write-Host "SDK              : $Sdk"
Write-Host "GRADLE_USER_HOME : $GradleUserHome"
Write-Host "Running          : gradlew.bat $($Tasks -join ' ')"

Push-Location $AndroidDir
try {
    & $Gradlew @Tasks @ProxyArgs --console=plain
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle task failed with exit code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}
