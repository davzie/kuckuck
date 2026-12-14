#!/bin/bash
# Overlay auf das Android-System (framework-res): Einstellungen, die Punkt ungünstig gesetzt hat.
# - Akkuwarnung bei 20 % statt 10 % (die Warnung kam zu spät)
# - Kleinste Helligkeit 1 statt 10 (Vorhang am Ohr wird praktisch dunkel; Helligkeit weiter absenkbar)
set -euo pipefail
# Vorher einmal overlay/build.sh laufen lassen (holt aapt2 und framework-res.apk nach overlay/work/).
O="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$O/.." && pwd)"
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
. "$ROOT/common/schluessel.sh"
cd "$O"
AAPT2="${AAPT2:-$(ls "${ANDROID_SDK:-$ROOT/sdk}"/build-tools/*/aapt2 2>/dev/null | tail -1 || true)}"
AAPT2="${AAPT2:-work/aapt2}"
[ -f work/framework-res.apk ] || adb pull /system/framework/framework-res.apk work/framework-res.apk >/dev/null
name=de.schlenstedt.mp02.overlay.android
w=work/android-system
rm -rf "$w" && mkdir -p "$w/res/values" "$w/compiled" out
cat > "$w/AndroidManifest.xml" <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$name" android:versionCode="1" android:versionName="1.0">
  <overlay android:targetPackage="android" android:priority="1" android:isStatic="true"/>
  <application android:hasCode="false"/>
</manifest>
EOF
cat > "$w/res/values/integers.xml" <<EOF
<resources>
  <integer name="config_lowBatteryWarningLevel">20</integer>
  <integer name="config_screenBrightnessSettingMinimum">1</integer>
</resources>
EOF
# Telefon ohne Touchscreen: Fenster nicht im Touch-Modus starten (sonst wird der erste Tastendruck verschluckt)
cat > "$w/res/values/bools.xml" <<EOF
<resources>
  <bool name="config_defaultInTouchMode">false</bool>
  <!-- Doze: Punkt hatte Androids Sparschlaf fuer ruhende Telefone abgeschaltet -->
  <bool name="config_enableAutoPowerModes">true</bool>
</resources>
EOF
"$AAPT2" compile --dir "$w/res" -o "$w/compiled/"
"$AAPT2" link -o "out/$name.unsigned.apk" -I work/framework-res.apk --manifest "$w/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 27 "$w"/compiled/*.flat
jarsigner -keystore "$KS" -storepass "$KP" -keypass "$KP" -sigalg SHA256withRSA -digestalg SHA-256 "out/$name.unsigned.apk" "$KA" >/dev/null
mv "out/$name.unsigned.apk" "out/$name.apk"
echo "OK out/$name.apk"
