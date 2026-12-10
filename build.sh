#!/bin/bash
# Builds app.apk from src/, res/, assets/. Needs JDK 17, build-tools 34, platform-34.
set -e
SDK=${ANDROID_SDK:-$HOME/sdk/android}
BT=$SDK/build-tools/34.0.0
AJ=$SDK/platforms/android-34/android.jar
APKSIG=${APKSIG:-$HOME/apksig.jar}
rm -rf out && mkdir -p out/classes out/dex
$BT/aapt2 compile --dir res -o out/res.zip
$BT/aapt2 link -o out/base.apk --manifest AndroidManifest.xml -I $AJ --min-sdk-version 26 --target-sdk-version 34 -A assets out/res.zip
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp $AJ:$APKSIG -d out/classes $(find src -name '*.java')
$BT/d8 --lib $AJ --release --min-api 26 --output out/dex $(find out/classes -name '*.class') $APKSIG
cp out/base.apk out/un.apk && (cd out/dex && zip -q ../un.apk classes.dex)
$BT/zipalign -f 4 out/un.apk out/al.apk
$BT/apksigner sign --ks ${KEYSTORE:-$HOME/factory/challenge.jks} --ks-pass pass:${KPASS:-challenge24} --out app.apk out/al.apk
$BT/apksigner verify app.apk
ls -la app.apk
