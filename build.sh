#!/bin/bash
# Builds app.apk from src/, res/, assets/. Needs JDK 17, build-tools 34, platform-34,
# and the jars in $LIBS (apksig, dexlib2, guava).
set -e
SDK=${ANDROID_SDK:-$HOME/sdk/android}
BT=$SDK/build-tools/34.0.0
AJ=$SDK/platforms/android-34/android.jar
LIBS=${LIBS:-$HOME/factory/lib}
APKSIG=$LIBS/apksig.jar
DEXLIB2=$LIBS/dexlib2.jar
GUAVA=$LIBS/guava-android.jar
for j in "$APKSIG" "$DEXLIB2" "$GUAVA"; do
  [ -f "$j" ] || { echo "missing jar: $j" >&2; exit 1; }
done
rm -rf out && mkdir -p out/classes out/dex out/rt out/rtdex

# The identity helper that gets injected into every clone. Built on its own so the clone gets a
# small dex (and so مُستنسِخ's own code does not carry it).
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp $AJ -d out/rt $(find src/com/mano/cloner/rt -name '*.java')
$BT/d8 --lib $AJ --release --min-api 21 --output out/rtdex $(find out/rt -name '*.class')
mkdir -p assets && cp out/rtdex/classes.dex assets/fakedevice.dex

$BT/aapt2 compile --dir res -o out/res.zip
$BT/aapt2 link -o out/base.apk --manifest AndroidManifest.xml -I $AJ --min-sdk-version 26 --target-sdk-version 34 -A assets out/res.zip

javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp $AJ:$APKSIG:$DEXLIB2:$GUAVA -d out/classes $(find src -name '*.java' ! -path 'src/com/mano/cloner/rt/*')
$BT/d8 --lib $AJ --release --min-api 26 --output out/dex $(find out/classes -name '*.class') $APKSIG $DEXLIB2 $GUAVA

cp out/base.apk out/un.apk && (cd out/dex && zip -q ../un.apk classes*.dex)
$BT/zipalign -f 4 out/un.apk out/al.apk
$BT/apksigner sign --ks ${KEYSTORE:-$HOME/factory/challenge.jks} --ks-pass pass:${KPASS:-challenge24} --out app.apk out/al.apk
$BT/apksigner verify app.apk
ls -la app.apk
