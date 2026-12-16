#!/bin/bash
# Baut die Tickets-App ohne Gradle: aapt2 -> javac -> d8 (mit ZXing fuer Aztec-/QR-Codes) -> zipalign -> apksigner.
set -euo pipefail
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export PATH=$JAVA_HOME/bin:$PATH
K=~/Projects/mp02/tickets
SDK=~/Projects/mp02/sdk
BT=$SDK/build-tools/34.0.0
JAR=$SDK/platforms/android-27/android.jar
cd "$K"
rm -rf build && mkdir -p build/res build/classes build/dex build/gen
$BT/aapt2 compile --dir res -o build/res/
$BT/aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A ../common/assets --java build/gen build/res/*.flat
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -bootclasspath "$HOME/Projects/mp02/sdk/lambdastub/out:$JAR" -cp libs/zxing-core.jar -d build/classes $(find src build/gen ../common -name "*.java")
$BT/d8 --min-api 26 --release --output build/dex $(find build/classes -name '*.class') libs/zxing-core.jar --lib "$JAR"
cp build/base.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes*.dex)
$BT/zipalign -f -p 4 build/unaligned.apk build/aligned.apk
KS=~/Projects/mp02/overlay/tools/overlay.jks
P=$(cat ~/Projects/mp02/overlay/tools/keypass)
$BT/apksigner sign --ks "$KS" --ks-pass pass:$P --key-pass pass:$P --out build/tickets.apk build/aligned.apk
echo "OK build/tickets.apk"
