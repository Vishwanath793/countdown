# Builds Countdown.apk on Windows without Gradle (aapt + javac + d8 + zipalign + apksigner),
# the Windows twin of build.sh. Tools live in C:\Users\DELL\android-build (override with $env:ANDROID_BUILD).
param([switch]$Debug)   # -Debug: debuggable test build (build\Countdown-debug.apk), for loading test data with adb run-as
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$tools = if ($env:ANDROID_BUILD) { $env:ANDROID_BUILD } else { "C:\Users\DELL\android-build" }
$env:JAVA_HOME = "$tools\jdk"
$env:Path = "$tools\jdk\bin;$env:Path"
$bt  = "$tools\sdk\build-tools\35.0.0"
$jar = "$tools\sdk\platforms\android-35\android.jar"

function Invoke-Step([string]$what, [scriptblock]$cmd) {
    & $cmd
    if ($LASTEXITCODE -ne 0) { throw "$what failed (exit $LASTEXITCODE)" }
}

if (Test-Path build) { Remove-Item -Recurse -Force build }
New-Item -ItemType Directory -Force build\gen, build\obj, build\dex | Out-Null

Invoke-Step "aapt (R.java)" { & "$bt\aapt.exe" package -f -m -J build\gen -M AndroidManifest.xml -S res -I $jar }

$sources = Get-ChildItem -Recurse -Filter *.java src, build\gen | ForEach-Object { $_.FullName }
Invoke-Step "javac" { & javac -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -bootclasspath $jar -classpath $jar -d build\obj $sources }

$classes = Get-ChildItem -Recurse -Filter *.class build\obj | ForEach-Object { $_.FullName }
Invoke-Step "d8" { & "$bt\d8.bat" --release --min-api 23 --lib $jar --output build\dex $classes }

$dbg = @(); if ($Debug) { $dbg = @("--debug-mode") }
Invoke-Step "aapt (package)" { & "$bt\aapt.exe" package -f -M AndroidManifest.xml -S res @dbg -A assets -I $jar -F build\unsigned.apk }
Push-Location build\dex
try { Invoke-Step "aapt add" { & "$bt\aapt.exe" add -f ..\unsigned.apk classes.dex | Out-Null } } finally { Pop-Location }
Invoke-Step "zipalign" { & "$bt\zipalign.exe" -f -p 4 build\unsigned.apk build\aligned.apk }

if (-not (Test-Path keystore.jks)) {
    Invoke-Step "keytool" { & keytool -genkeypair -keystore keystore.jks -storepass countdown -keypass countdown -alias countdown `
        -keyalg RSA -keysize 2048 -validity 36500 -dname "CN=Countdown, O=Vinayak" }
}
$out = if ($Debug) { "build\Countdown-debug.apk" } else { "build\Countdown.apk" }
Invoke-Step "apksigner" { & "$bt\apksigner.bat" sign --ks keystore.jks --ks-pass pass:countdown --key-pass pass:countdown `
    --ks-key-alias countdown --min-sdk-version 23 --out $out build\aligned.apk }
Invoke-Step "apksigner verify" { & "$bt\apksigner.bat" verify $out }

Get-Item $out | Select-Object FullName, @{n='KB';e={[math]::Round($_.Length/1KB)}}
