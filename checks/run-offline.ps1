<#
.SYNOPSIS
Runs the offline regression checks with PowerShell, JDK 17 or later, and Python 3.
.PARAMETER JsonJar
Path to a local copy of org.json:json:20240303 for a network-free first run.
By default, the script gets the pinned dependency from Maven Central and caches it in build/deps.
.EXAMPLE
./checks/run-offline.ps1 -JsonJar C:/dependencies/json-20240303.jar
#>
param(
    [string]$JsonJar
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$ExecutableSuffix = if ([IO.Path]::DirectorySeparatorChar -eq '\') { '.exe' } else { '' }
$Javac = "javac$ExecutableSuffix"
$Java = "java$ExecutableSuffix"
if ($env:JAVA_HOME) {
    $ConfiguredJavac = Join-Path $env:JAVA_HOME "bin/$Javac"
    $ConfiguredJava = Join-Path $env:JAVA_HOME "bin/$Java"
    if ((Test-Path -LiteralPath $ConfiguredJavac -PathType Leaf) -and
            (Test-Path -LiteralPath $ConfiguredJava -PathType Leaf)) {
        $Javac = $ConfiguredJavac
        $Java = $ConfiguredJava
    }
}
if (!(Get-Command $Javac -CommandType Application -ErrorAction SilentlyContinue) -or
        !(Get-Command $Java -CommandType Application -ErrorAction SilentlyContinue)) {
    throw 'A JDK is required. Set JAVA_HOME to your JDK or add its bin directory to PATH.'
}
$Python = Get-Command python, python3 -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if (!$Python) { throw 'Python 3 is required. Add its executable directory to PATH.' }

$JsonFile = 'json-20240303.jar'
$JsonUrl = "https://repo.maven.apache.org/maven2/org/json/json/20240303/$JsonFile"
$JsonSha256 = '3CF6CD6892E32E2B4C1C39E0F52F5248A2F5B37646FDFBB79A66B46B618414ED'

function Assert-JsonJar([string]$Artifact) {
    if ((Get-FileHash -LiteralPath $Artifact -Algorithm SHA256).Hash -ne $JsonSha256) {
        throw "SHA-256 mismatch for $Artifact. Supply the official $JsonFile from $JsonUrl."
    }
}

if (!$JsonJar) {
    $Dependencies = Join-Path $Root 'build/deps'
    $JsonJar = Join-Path $Dependencies $JsonFile
    if (!(Test-Path -LiteralPath $JsonJar -PathType Leaf)) {
        New-Item -ItemType Directory -Force $Dependencies | Out-Null
        $Download = Join-Path $Dependencies ("$JsonFile." + [Guid]::NewGuid().ToString('N') + '.download')
        try {
            try {
                Invoke-WebRequest -UseBasicParsing -TimeoutSec 45 -Uri $JsonUrl -OutFile $Download
            } catch {
                throw "Could not download $JsonUrl. Provide an existing copy with -JsonJar. $($_.Exception.Message)"
            }
            Assert-JsonJar $Download
            try {
                [IO.File]::Move($Download, $JsonJar)
            } catch [IO.IOException] {
                if (!(Test-Path -LiteralPath $JsonJar -PathType Leaf)) { throw }
            }
        } finally {
            if (Test-Path -LiteralPath $Download -PathType Leaf) {
                Remove-Item -LiteralPath $Download
            }
        }
    }
}
$JsonJar = (Resolve-Path -LiteralPath $JsonJar).ProviderPath
Assert-JsonJar $JsonJar

$Build = Join-Path $Root ('build/offline-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $Build | Out-Null
$Sources = @(
    'src/com/mokui/buplife/life/LifeSchedule.java',
    'src/com/mokui/buplife/life/LifeExamUpdates.java',
    'src/com/mokui/buplife/campus/CampusClient.java',
    'src/com/mokui/buplife/campus/CampusExam.java',
    'src/com/mokui/buplife/campus/CampusData.java',
    'src/com/mokui/buplife/campus/PersonalTimetable.java',
    'src/com/mokui/buplife/homework/CourseData.java',
    'src/com/mokui/buplife/homework/AttachmentTransfer.java',
    'src/com/mokui/buplife/personal/PersonalRules.java',
    'stubs/com/mokui/buplife/agenda/Event.java',
    'stubs/com/mokui/buplife/timetable/model/Course.java',
    'stubs/com/mokui/buplife/timetable/model/Section.java',
    'stubs/com/mokui/buplife/timetable/model/Timetable.java',
    'tools/LifeScheduleCheck.java',
    'tools/LifeExamCheck.java',
    'checks/campus/CampusCheck.java',
    'checks/campus/PersonalTimetableCheck.java',
    'checks/courses/CourseDataCheck.java',
    'checks/courses/AttachmentTransferCheck.java',
    'checks/personal/PersonalRulesCheck.java'
) | ForEach-Object { Join-Path $Root $_ }

& $Javac -encoding UTF-8 -cp $JsonJar -d $Build @Sources
if ($LASTEXITCODE -ne 0) { throw 'Offline test compilation failed.' }

$Classpath = @($Build, $JsonJar) -join [IO.Path]::PathSeparator
foreach ($Check in @('life.LifeScheduleCheck', 'life.LifeExamCheck', 'campus.CampusCheck', 'campus.PersonalTimetableCheck',
    'homework.CourseDataCheck', 'homework.AttachmentTransferCheck', 'personal.PersonalRulesCheck')) {
    & $Java '-Dfile.encoding=UTF-8' -cp $Classpath "com.mokui.buplife.$Check"
    if ($LASTEXITCODE -ne 0) { throw "Offline test failed: $Check" }
}
& $Python.Source (Join-Path $PSScriptRoot 'personal/personal_storage_check.py')
if ($LASTEXITCODE -ne 0) { throw 'SQLite storage check failed.' }
