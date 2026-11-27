#!/bin/bash
# Builds QTrack.apk with only a JDK + Android SDK build-tools/platform 34 (no Gradle).
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}
BT=$SDK/build-tools/34.0.0
JAR=$SDK/platforms/android-34/android.jar
rm -rf out && mkdir -p out/classes out/dex out/gen
$BT/aapt2 compile --dir res -o out/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml --min-sdk-version 26 --target-sdk-version 34 --version-code 1 --version-name 1.0 -o out/base.apk out/res.zip --java out/gen
javac -g:none -nowarn -source 11 -target 11 -encoding UTF-8 -classpath $JAR -d out/classes $(find src out/gen -name '*.java')
$BT/d8 --release --min-api 26 --lib $JAR --output out/dex $(find out/classes -name '*.class')
cp out/base.apk out/unsigned.apk
(cd out/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f -p 4 out/unsigned.apk out/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias qtrack -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=QTrack' >/dev/null 2>&1
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --ks-key-alias qtrack --out out/QTrack.apk out/aligned.apk
$BT/apksigner verify out/QTrack.apk
ls -l out/QTrack.apk
