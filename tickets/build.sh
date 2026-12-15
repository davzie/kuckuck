#!/bin/bash
# Baut die App „Tickets“ ohne Gradle: aapt2 -> javac -> d8 (mit ZXing fuer Aztec-/QR-Codes) -> zipalign -> apksigner.
set -euo pipefail
K="$(cd "$(dirname "$0")" && pwd)"
. "$K/../common/bau.sh"   # SDK, JAR, Lambda-Stub, Signaturschluessel
cd "$K"
[ -f libs/zxing-core.jar ] || { echo "libs/zxing-core.jar fehlt: ZXing core 3.3.x (Apache-2.0) von Maven Central nach tickets/libs/zxing-core.jar legen" >&2; exit 1; }
rm -rf build && mkdir -p build/res build/classes build/dex build/gen
$BT/aapt2 compile --dir res -o build/res/
$BT/aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A ../common/assets --java build/gen build/res/*.flat
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -bootclasspath "$LAMBDA:$JAR" -cp libs/zxing-core.jar -d build/classes $(find src build/gen ../common -name "*.java")
$BT/d8 --min-api 26 --release --output build/dex $(find build/classes -name '*.class') libs/zxing-core.jar --lib "$JAR"
cp build/base.apk build/unaligned.apk
(cd build/dex && zip -q ../unaligned.apk classes*.dex)
$BT/zipalign -f -p 4 build/unaligned.apk build/aligned.apk
$BT/apksigner sign --ks "$KS" --ks-key-alias "$KA" --ks-pass "pass:$KP" --key-pass "pass:$KP" --out build/tickets.apk build/aligned.apk
echo "OK build/tickets.apk"
