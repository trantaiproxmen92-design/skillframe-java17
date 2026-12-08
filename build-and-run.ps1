$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$jdk17 = "C:\Program Files\Java\jdk-17\bin"
$javac = if (Test-Path "$jdk17\javac.exe") { "$jdk17\javac.exe" } else { "javac" }
$jar   = if (Test-Path "$jdk17\jar.exe")   { "$jdk17\jar.exe" }   else { "jar" }
$java  = if (Test-Path "$jdk17\java.exe")  { "$jdk17\java.exe" }  else { "java" }

New-Item -ItemType Directory -Force -Path "target\classes" | Out-Null
$sources = Get-ChildItem -Path "src\main\java" -Filter "*.java" -Recurse | ForEach-Object { $_.FullName }

Write-Host "[SkillFrame Java 17] Compiling with $javac ..."
& $javac --release 17 -encoding UTF-8 -d target\classes $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Copy-Item -Path "src\main\resources\*" -Destination "target\classes" -Recurse -Force
& $jar cfe target\skillframe-java17-1.4.2.jar com.skillframe.SkillFrameApp -C target\classes .
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$port = if ($env:SKILLFRAME_PORT) { $env:SKILLFRAME_PORT } else { "4173" }
Write-Host "[SkillFrame Java 17] Built target\skillframe-java17-1.4.2.jar. Starting on http://127.0.0.1:$port"
& $java -jar target\skillframe-java17-1.4.2.jar --port $port
