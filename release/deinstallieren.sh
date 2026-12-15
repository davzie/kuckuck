#!/bin/bash
# Entfernt kuckuck (Stufe 1) und stellt Punkts Ausgangszustand wieder her.
# Vorher im Helfer „Farben“ auf „Punkt-Grün“ stellen: Nur so kommt Punkts gesichertes Hintergrundbild zurück.
cd "$(dirname "$0")"
. ./gemeinsam.sh   # App-Liste (apps.txt) und Punkts ersetzte Apps
ist_mp02 && read -r -p "$(tx "Farben im Helfer auf Punkt-Grün gestellt? Enter = weiter " "Colors in Helper set to Punkt green? Enter = continue ")" _
# Erst Punkts Apps wieder einschalten und zum Standard machen, dann unsere entfernen – nie ohne Startbildschirm/Telefon dastehen
if ist_mp02; then
  punkt_einschalten
  adb shell cmd package set-home-activity com.android.launcher3/.Launcher >/dev/null 2>&1
  adb shell telecom set-default-dialer com.android.dialer >/dev/null 2>&1
  adb shell settings put secure sms_default_application com.android.mms
fi
adb shell settings put global mp02_farbe 0
ist_mp02 && adb shell settings put secure accessibility_display_inversion_enabled 0
ist_mp02 && adb shell settings delete secure enabled_accessibility_services
adb shell settings delete global mp02_tastenhilfe
adb shell settings delete global mp02_akzent
for d in 2 3 4 5 6 7 8 9; do adb shell settings delete global mp02_kurz$d >/dev/null 2>&1; done   # Kurzwahl der Kontakte-App
if ist_mp02; then
  for k in animator_duration_scale window_animation_scale transition_animation_scale; do adb shell settings put global $k 1; done
  adb shell settings put system vibrate_when_ringing 0
  adb shell settings put global low_power_trigger_level 15
  adb shell settings put secure night_display_activated 0
fi
adb shell settings put global low_power 0                    # falls der Ruhemodus des Helfers noch an war
adb shell settings put global zen_mode 0                     # falls die Schlafenszeit des Weckers gerade „Nicht stören“ hielt
W=5; ist_mp02 || W=1   # andere Telefone: Startbildschirm, Telefon und SMS fallen beim Entfernen von selbst auf die Apps des Telefons zurueck
for a in $(namen); do adb uninstall "$(paket "$a")" </dev/null; sleep $W; done
tx "Fertig. AnkiDroid bleibt installiert (eigene App, ggf. von Hand entfernen)." "Done. AnkiDroid stays installed (separate app, remove by hand if you like)."
tx "Dateien bleiben auf dem Telefon: /sdcard/Notizen, /sdcard/MP02, /sdcard/Klangraeume, Sprachnotizen." "Files stay on the phone: /sdcard/Notizen, /sdcard/MP02, /sdcard/Klangraeume, Sprachnotizen."
