#!/usr/bin/env bash
# Builds Countdown.apk without Gradle, using aapt + javac + dx + zipalign + apksigner.
set -euo pipefail
cd "$(dirname "$0")"
SDK_JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf build && mkdir -p build/gen build/obj

aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$SDK_JAR"
javac -nowarn -Xlint:-options -source 8 -target 8 -bootclasspath "$SDK_JAR" -classpath "$SDK_JAR" \
      -d build/obj $(find src build/gen -name '*.java')
dalvik-exchange --dex --output=build/classes.dex build/obj
aapt package -f -M AndroidManifest.xml -S res -A assets -I "$SDK_JAR" -F build/unsigned.apk
(cd build && aapt add -f unsigned.apk classes.dex >/dev/null)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk

if [ ! -f keystore.jks ]; then
  keytool -genkeypair -keystore keystore.jks -storepass countdown -keypass countdown -alias countdown \
          -keyalg RSA -keysize 2048 -validity 36500 -dname "CN=Countdown, O=Vinayak" >/dev/null 2>&1
fi
apksigner sign --ks keystore.jks --ks-pass pass:countdown --key-pass pass:countdown \
               --ks-key-alias countdown --min-sdk-version 23 --out build/Countdown.apk build/aligned.apk
apksigner verify --verbose build/Countdown.apk | head -5
ls -l build/Countdown.apk
