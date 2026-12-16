#!/bin/bash
# Overlay auf das Android-System (framework-res): Einstellungen, die Punkt ungünstig gesetzt hat.
# - Akkuwarnung bei 20 % statt 10 % (Forum: Warnung kommt zu spät)
# - Kleinste Helligkeit 1 statt 10 (Vorhang am Ohr wird praktisch dunkel; Helligkeit weiter absenkbar)
set -euo pipefail
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export PATH=$JAVA_HOME/bin:$PATH
cd ~/Projects/mp02/overlay
name=de.schlenstedt.mp02.overlay.android
w=work/android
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
tools/aapt2 compile --dir "$w/res" -o "$w/compiled/"
tools/aapt2 link -o "out/$name.unsigned.apk" -I tools/framework-res.apk --manifest "$w/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 27 "$w"/compiled/*.flat
P=$(cat tools/keypass)
jarsigner -keystore tools/overlay.jks -storepass "$P" -keypass "$P" -sigalg SHA256withRSA -digestalg SHA-256 "out/$name.unsigned.apk" mp02 >/dev/null
mv "out/$name.unsigned.apk" "out/$name.apk"
echo "OK out/$name.apk"
