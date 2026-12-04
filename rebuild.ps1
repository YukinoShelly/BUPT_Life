param(
    [Parameter(Mandatory = $true)]
    [string]$BaseApk,
    [switch]$Preview,
    [string]$PreviewKeystore,
    [switch]$CheckQrViewport,
    [string]$Keystore,
    [string]$KeyAlias
)

$ErrorActionPreference = 'Stop'
$BaseHash = '84a2da06727c4679e04816ceb54e0e773300232cb4bde750a6a04a2bdf6434af'
$OriginalSigner = '71a72ba784f5d15c784668d136de2925fe983a271aa5f8ae27bc1f757b19cc82'
$VersionName = '1.3.3'
$VersionCode = 13

function Invoke-BuildTool($File, [string[]]$Arguments) {
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Build tool failed ($LASTEXITCODE): $File"
    }
}

$BaseApk = (Resolve-Path -LiteralPath $BaseApk).Path
if ((Get-FileHash -LiteralPath $BaseApk -Algorithm SHA256).Hash -ne $BaseHash) {
    throw 'This overlay requires the exact supplied BUPT生活 v1.1.0 APK.'
}
if ($Preview -and ($Keystore -or $KeyAlias)) {
    throw 'Preview uses its own local signing key.'
}
if ($PreviewKeystore -and !$Preview) { throw '-PreviewKeystore requires -Preview.' }
if ([bool]$Keystore -ne [bool]$KeyAlias) {
    throw 'Provide both -Keystore and -KeyAlias for an in-place upgrade build.'
}

$Sdk = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT,
    (Join-Path $env:LOCALAPPDATA 'Android\Sdk'),
    'C:\Program Files (x86)\Android\android-sdk', 'C:\Program Files\Android\android-sdk') |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'platforms')) } | Select-Object -First 1
if (!$Sdk) { throw 'Android SDK not found. Set ANDROID_HOME.' }

$Jdk = @($env:JAVA_HOME, 'C:\Program Files\Android\openjdk\jdk-21.0.8') |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'bin\javac.exe')) } | Select-Object -First 1
if (!$Jdk) {
    $JavacCommand = Get-Command javac.exe -ErrorAction SilentlyContinue
    if (!$JavacCommand) { throw 'JDK 17+ not found. Set JAVA_HOME.' }
    $Jdk = Split-Path -Parent (Split-Path -Parent $JavacCommand.Source)
}
$env:JAVA_HOME = $Jdk
$Java = Join-Path $Jdk 'bin\java.exe'
$Javac = Join-Path $Jdk 'bin\javac.exe'
$Jar = Join-Path $Jdk 'bin\jar.exe'
$Python = (Get-Command python.exe).Source

$Platform = Get-ChildItem (Join-Path $Sdk 'platforms') -Directory |
    Where-Object { Test-Path (Join-Path $_.FullName 'android.jar') } |
    Sort-Object {[int]($_.Name -replace '^android-(\d+).*$', '$1')} -Descending | Select-Object -First 1
if (!$Platform) { throw 'Install an Android SDK platform.' }
$AndroidJar = Join-Path $Platform.FullName 'android.jar'
$BuildTools = Get-ChildItem (Join-Path $Sdk 'build-tools') -Directory |
    Where-Object { Test-Path (Join-Path $_.FullName 'lib\d8.jar') } |
    Sort-Object {[version]($_.Name -replace '-.*$', '')} -Descending | Select-Object -First 1
if (!$BuildTools) { throw 'Install the Android SDK Build Tools.' }
$D8 = Join-Path $BuildTools.FullName 'lib\d8.jar'
$ApkSigner = Join-Path $BuildTools.FullName 'lib\apksigner.jar'
$Aapt2 = Join-Path $BuildTools.FullName 'aapt2.exe'
$ZipAlign = Join-Path $BuildTools.FullName 'zipalign.exe'

$SmaliLib = Join-Path $Sdk 'cmdline-tools\latest\lib\external'
if (!(Test-Path $SmaliLib)) { throw 'Install Android SDK Command-line Tools (latest).' }
$SmaliJars = @(Get-ChildItem $SmaliLib -Recurse -Filter *.jar |
    Where-Object { $_.Name -match '^(smali-|guava-|failureaccess-)' })
if (!($SmaliJars.Name -match '^smali-dexlib2-')) { throw 'SDK dexlib2 was not found.' }
$DexLib = $SmaliJars.FullName -join [IO.Path]::PathSeparator

$BuildRoot = Join-Path $PSScriptRoot 'build'
$Work = Join-Path $BuildRoot ([Guid]::NewGuid().ToString('N'))
$Stubs = Join-Path $Work 'stubs'
$Overlay = Join-Path $Work 'overlay'
$ToolClasses = Join-Path $Work 'tools'
$DexDir = Join-Path $Work 'dex'
$Dist = Join-Path $PSScriptRoot 'dist'
New-Item -ItemType Directory -Force -Path $Stubs, $Overlay, $ToolClasses, $DexDir, $Dist | Out-Null

$StubSources = @(Get-ChildItem (Join-Path $PSScriptRoot 'stubs') -Recurse -Filter *.java).FullName
$OverlaySources = @(Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter *.java).FullName
Invoke-BuildTool $Javac (@('-encoding', 'UTF-8', '--release', '8', '-cp', $AndroidJar,
    '-d', $Stubs) + $StubSources)
Invoke-BuildTool $Javac (@('-encoding', 'UTF-8', '--release', '8', '-cp', "$AndroidJar;$Stubs",
    '-d', $Overlay) + $OverlaySources)
$CoreChecks = @((Join-Path $PSScriptRoot 'tools\AuthNavigationCheck.java'),
    (Join-Path $PSScriptRoot 'tools\LifeScheduleCheck.java'), (Join-Path $PSScriptRoot 'tools\LifeExamCheck.java'),
    (Join-Path $PSScriptRoot 'tools\PersonalSyncCheck.java'))
Invoke-BuildTool $Javac (@('-encoding', 'UTF-8', '-cp', "$AndroidJar;$Stubs;$Overlay",
    '-d', $ToolClasses) + $CoreChecks)
Invoke-BuildTool $Java @('-cp', "$ToolClasses;$Overlay;$Stubs;$AndroidJar",
    'com.mokui.buplife.homework.AuthNavigationCheck')
$Node = Get-Command node.exe -ErrorAction SilentlyContinue
if ($Node) {
    Invoke-BuildTool $Node.Source @((Join-Path $PSScriptRoot 'checks\courses\QrLoginCheck.mjs'),
        $Java, "$ToolClasses;$Overlay;$Stubs;$AndroidJar")
}
if ($CheckQrViewport) {
    if (!$Node) { throw 'Node.js is required for the Chromium viewport checks.' }
    $Browser = @('C:\Program Files\Google\Chrome\Application\chrome.exe',
        'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe') |
        Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
    if (!$Browser) { throw 'Chrome or Edge is required for the viewport checks.' }
    $Focus = Join-Path $Work 'qr-focus.js'
    $Full = Join-Path $Work 'qr-full-page.js'
    $Emit = @('-Dfile.encoding=UTF-8', '-cp', "$ToolClasses;$Overlay;$Stubs;$AndroidJar",
        'com.mokui.buplife.homework.AuthNavigationCheck')
    Invoke-BuildTool $Java ($Emit + 'qr-layout') | Set-Content -LiteralPath $Focus -Encoding UTF8
    Invoke-BuildTool $Java ($Emit + 'qr-full-page') | Set-Content -LiteralPath $Full -Encoding UTF8
    Invoke-BuildTool $Node.Source @((Join-Path $PSScriptRoot 'checks\courses\QrViewportCheck.mjs'),
        $Focus, $Browser, $Full)
}
Invoke-BuildTool $Java @('-cp', "$ToolClasses;$Overlay;$Stubs;$AndroidJar",
    'com.mokui.buplife.life.LifeScheduleCheck')
Invoke-BuildTool $Java @('-cp', "$ToolClasses;$Overlay;$Stubs;$AndroidJar",
    'com.mokui.buplife.life.LifeExamCheck')
Invoke-BuildTool $Java @('-cp', "$ToolClasses;$Overlay;$Stubs;$AndroidJar",
    'com.mokui.buplife.campus.PersonalSyncCheck')
$StubJar = Join-Path $Work 'stubs.jar'
$OverlayJar = Join-Path $Work 'overlay.jar'
Invoke-BuildTool $Jar @('--create', '--file', $StubJar, '-C', $Stubs, '.')
Invoke-BuildTool $Jar @('--create', '--file', $OverlayJar, '-C', $Overlay, '.')
Invoke-BuildTool $Java @('-cp', $D8, 'com.android.tools.r8.D8', '--min-api', '26',
    '--release', '--lib', $AndroidJar, '--classpath', $StubJar, '--output', $DexDir, $OverlayJar)

$DexTool = Join-Path $PSScriptRoot 'tools\IntegrateDex.java'
$OverlayDex = Join-Path $DexDir 'classes.dex'
$MergedDex = Join-Path $Work 'classes.dex'
Invoke-BuildTool $Javac @('-proc:none', '-cp', $DexLib, '-d', $ToolClasses, $DexTool)
Invoke-BuildTool $Java @('-cp', "$ToolClasses;$DexLib", 'IntegrateDex', $BaseApk, $OverlayDex, $MergedDex)

$UnsignedApk = Join-Path $Work 'unsigned.apk'
$AlignedApk = Join-Path $Work 'aligned.apk'
$PackArgs = @((Join-Path $PSScriptRoot 'tools\repack_apk.py'), $BaseApk, $MergedDex, $UnsignedApk)
if ($Preview) { $PackArgs += '--preview' }
Invoke-BuildTool $Python $PackArgs
Invoke-BuildTool $ZipAlign @('-f', '4', $UnsignedApk, $AlignedApk)
Invoke-BuildTool $ZipAlign @('-c', '4', $AlignedApk)

$Apk = $AlignedApk
$Name = "BUPTLife-$VersionName-unsigned.apk"
$SignArgs = @()
if ($Preview) {
    $Keystore = if ($PreviewKeystore) {
        (Resolve-Path -LiteralPath $PreviewKeystore).Path
    } else {
        Join-Path $BuildRoot 'preview-signing.p12'
    }
    $KeyAlias = 'buptlife-preview'
    if (!(Test-Path $Keystore)) {
        Invoke-BuildTool (Join-Path $Jdk 'bin\keytool.exe') @('-genkeypair', '-storetype', 'PKCS12',
            '-keystore', $Keystore, '-alias', $KeyAlias, '-storepass', 'android',
            '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=BUPT Life Preview')
    }
    $SignArgs = @('--ks-pass', 'pass:android')
    $Name = "BUPTLife-$VersionName-preview.apk"
} elseif ($Keystore) {
    $Keystore = (Resolve-Path -LiteralPath $Keystore).Path
    if ($env:BUPTLIFE_KS_PASS) { $SignArgs += @('--ks-pass', 'env:BUPTLIFE_KS_PASS') }
    if ($env:BUPTLIFE_KEY_PASS) { $SignArgs += @('--key-pass', 'env:BUPTLIFE_KEY_PASS') }
    $Name = "BUPTLife-$VersionName.apk"
}

if ($Keystore) {
    $Apk = Join-Path $Work 'signed.apk'
    Invoke-BuildTool $Java (@('-jar', $ApkSigner, 'sign', '--ks', $Keystore, '--ks-key-alias', $KeyAlias,
        '--out', $Apk) + $SignArgs + $AlignedApk)
    $CertReport = Invoke-BuildTool $Java @('-jar', $ApkSigner, 'verify', '--print-certs', $Apk)
    $CertReport | Write-Host
    if (!$Preview -and !($CertReport -match "certificate SHA-256 digest: $OriginalSigner$")) {
        throw 'Signing certificate differs from the supplied v1.1.0 APK. Upgrade APK was not published.'
    }
    Invoke-BuildTool $ZipAlign @('-c', '4', $Apk)
}

$Package = if ($Preview) { 'com.mokui.buplife.preview' } else { 'com.mokui.buplife' }
$Badging = Invoke-BuildTool $Aapt2 @('dump', 'badging', $Apk)
if (!($Badging -match "^package: name='$([regex]::Escape($Package))' versionCode='$VersionCode' versionName='$([regex]::Escape($VersionName))'") -or
    !($Badging -match "^launchable-activity: name='com\.mokui\.buplife\.AppActivity'")) {
    throw 'Unexpected application ID, version or launch activity.'
}
$Output = Join-Path $Dist $Name
Copy-Item -LiteralPath $Apk -Destination $Output -Force
$Hash = (Get-FileHash -LiteralPath $Output -Algorithm SHA256).Hash.ToLowerInvariant()
"$Hash  $Name" | Set-Content -LiteralPath "$Output.sha256" -Encoding ASCII
Write-Host "APK: $Output"
Write-Host "SHA-256: $Hash"
