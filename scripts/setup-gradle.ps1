param(
    [string]$GradleVersion = '8.11.1',
    [string]$CacheRoot = 'D:\BUPT_Life_Cache\gradle'
)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$AndroidDir = Join-Path $RepoRoot 'android'
$Jdk = @($env:JAVA_HOME, 'C:\Program Files\Android\openjdk\jdk-21.0.8') |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'bin\java.exe')) } | Select-Object -First 1
if (!$Jdk) { throw 'JDK 17/21 not found. Please set JAVA_HOME.' }
$env:JAVA_HOME = $Jdk
$env:GRADLE_USER_HOME = Join-Path $CacheRoot 'user-home'
$env:PATH = "$(Join-Path $Jdk 'bin');$env:PATH"

$ProxyArgs = @()
$Inet = Get-ItemProperty -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings' -ErrorAction SilentlyContinue
if ($Inet -and $Inet.ProxyEnable -eq 1 -and $Inet.ProxyServer -match '^([^:]+):(\d+)$') {
    $h = $Matches[1]; $p = $Matches[2]
    $ProxyArgs += @("-Dhttp.proxyHost=$h", "-Dhttp.proxyPort=$p", "-Dhttps.proxyHost=$h", "-Dhttps.proxyPort=$p")
    Write-Host "Using Windows system proxy: ${h}:${p}"
}

$WrapperBat = Join-Path $AndroidDir 'gradlew.bat'
$WrapperJar = Join-Path $AndroidDir 'gradle\wrapper\gradle-wrapper.jar'
if ((Test-Path $WrapperBat) -and (Test-Path $WrapperJar)) {
    Write-Host "Gradle wrapper already present at $WrapperBat"
    exit 0
}

$BootstrapDir = Join-Path $CacheRoot 'bootstrap'
New-Item -ItemType Directory -Force -Path $BootstrapDir, $env:GRADLE_USER_HOME | Out-Null
$ZipPath = Join-Path $BootstrapDir "gradle-$GradleVersion-bin.zip"
$ExtractDir = Join-Path $BootstrapDir "gradle-$GradleVersion"
$GradleBin = Join-Path $ExtractDir 'bin\gradle.bat'

if (!(Test-Path $GradleBin)) {
    if (!(Test-Path $ZipPath) -or (Get-Item $ZipPath).Length -lt 50000000) {
        $Urls = @(
            "https://mirrors.cloud.tencent.com/gradle/gradle-$GradleVersion-bin.zip",
            "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip"
        )
        $downloaded = $false
        foreach ($Url in $Urls) {
            Write-Host "Downloading Gradle $GradleVersion to $ZipPath from $Url ..."
            & curl.exe -fSL --retry 2 --connect-timeout 15 -o $ZipPath $Url
            if ($LASTEXITCODE -eq 0 -and (Test-Path $ZipPath) -and (Get-Item $ZipPath).Length -gt 50000000) {
                $downloaded = $true
                break
            }
        }
        if (!$downloaded) { throw "Failed to download Gradle $GradleVersion." }
    }
    Write-Host "Extracting Gradle $GradleVersion to $BootstrapDir ..."
    & tar.exe -xf $ZipPath -C $BootstrapDir
    if ($LASTEXITCODE -ne 0) { throw "Failed to extract $ZipPath" }
}

# Generate wrapper cleanly in an isolated temp dir so project plugins do not block wrapper generation
$TempProj = Join-Path $BootstrapDir 'wrapper-gen'
New-Item -ItemType Directory -Force -Path $TempProj | Out-Null
"" | Set-Content -LiteralPath (Join-Path $TempProj 'settings.gradle') -Encoding ascii
Push-Location $TempProj
try {
    & $GradleBin wrapper --gradle-version $GradleVersion --distribution-type bin --gradle-distribution-url "https://mirrors.cloud.tencent.com/gradle/gradle-$GradleVersion-bin.zip" @ProxyArgs
    if ($LASTEXITCODE -ne 0) { throw "gradle wrapper failed ($LASTEXITCODE)" }
    New-Item -ItemType Directory -Force -Path (Join-Path $AndroidDir 'gradle\wrapper') | Out-Null
    Copy-Item (Join-Path $TempProj 'gradlew') (Join-Path $AndroidDir 'gradlew') -Force
    Copy-Item (Join-Path $TempProj 'gradlew.bat') (Join-Path $AndroidDir 'gradlew.bat') -Force
    Copy-Item (Join-Path $TempProj 'gradle\wrapper\*') (Join-Path $AndroidDir 'gradle\wrapper') -Force
    Write-Host "Gradle wrapper initialized on D: cache at $CacheRoot"
} finally {
    Pop-Location
}
