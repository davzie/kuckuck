#!/bin/bash
# kuckuck – MP02 (1. Generation) entsperren, genau der Weg, der am 12./13.12. am eigenen MP02 lief.
# Grundlage: remowashere/punkt-mp02-gen1-unlock (MIT), eingebunden als Fork moschle/punkt-mp02-gen1-unlock
# (Ordner unlock/ im Paket). Punkts Software wird nie verteilt: gepatcht wird nur die Kopie vom eigenen Telefon.
#
# Ablauf (jeder Schritt wird geprueft, bei einem Fehler wird nichts weiter aufgespielt):
#   1 Bootloader entsperren (fastboot flashing unlock – loescht alle Daten)
#   2 Vollsicherung per lk2nd: boot, recovery, system, vendor -> sicherung/ + pruefsummen.txt
#   3 Installationssperre in der KOPIE von system patchen (1 Byte in services, remowasheres Skripte)
#   4 gepatchtes system per lk2nd aufspielen, Test-Installation
# Neu starten setzt fort: ein bereits entsperrter Bootloader und eine vorhandene Sicherung werden erkannt.
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
stopp() { echo "  ✕ $1"; exit 1; }
frage() { read -r -p "  $1 $(tx "[j/n]" "[y/n]") " x; case "$x" in j|J|y|Y) return 0 ;; *) return 1 ;; esac; }
. ./sicher.sh

U=unlock/scripts
DBG="$(command -v debugfs || echo /opt/homebrew/opt/e2fsprogs/sbin/debugfs)"
FSCK="$(command -v e2fsck || echo /opt/homebrew/opt/e2fsprogs/sbin/e2fsck)"
VDEX="$(command -v vdexExtractor || echo "$PWD/tools/vdexExtractor")"
ARB="${ARBEIT:-arbeit}"
# e2fsck ohne Schreiben; Androids eigene Abbilder melden immer „Padding at end of inode bitmap is not set“ – das ist harmlos
fs_sauber() {
  local out rc; out=$("$FSCK" -fn "$1" 2>&1); rc=$?
  [ $rc = 0 ] && return 0
  [ $rc = 4 ] && ! printf '%s\n' "$out" | grep -E "\? no$" | grep -vq "Padding at end of inode bitmap is not set"
}

tx "kuckuck – MP02 entsperren" "kuckuck – unlock the MP02"
tx "  EXPERIMENTELL: Dieser Ablauf ist an einem noch gesperrten MP02 ungetestet. Ohne laufendes Android gibt es keinen bekannten Weg zurueck in Fastboot." \
   "  EXPERIMENTAL: this flow has not been tested on a still-locked MP02. Without a running Android there is no known way back into fastboot."

# --- Voraussetzungen am Rechner ---
for w in "$DBG" "$FSCK"; do [ -x "$w" ] || stopp "$(tx "e2fsprogs fehlt (Mac: brew install e2fsprogs)." "e2fsprogs missing (Mac: brew install e2fsprogs).")"; done
[ -x "$VDEX" ] || stopp "$(tx "vdexExtractor fehlt (liegt fuer Mac mit Apple-Chip in tools/, sonst: github.com/anestisb/vdexExtractor bauen)." \
                              "vdexExtractor missing (bundled for Apple-silicon Macs in tools/, otherwise build github.com/anestisb/vdexExtractor).")"
command -v python3 >/dev/null || stopp "python3 fehlt / missing"
command -v zip >/dev/null || stopp "zip fehlt / missing"
for f in lk2nd.img "$U/patch_install_gate.py" "$U/deploy_to_system.sh"; do [ -f "$f" ] || stopp "$f fehlt / missing"; done

# --- Telefon ---
tx "  Warte auf das Telefon (USB-Debugging an) …" "  Waiting for the phone (USB debugging on) …"
adb wait-for-device </dev/null
g() { adb shell getprop "$1" </dev/null 2>/dev/null | tr -d '\r'; }
ist_mp02 || stopp "$(tx "Kein MP02 angeschlossen." "No MP02 connected.")"
[ "$(g ro.build.version.sdk)" = 27 ] || stopp "$(tx "Nur fuer das MP02 der 1. Generation (Android 8.1)." "Only for the 1st-generation MP02 (Android 8.1).")"
akku_pruefen

if [ "$(g ro.boot.flash.locked)" = 0 ]; then
  tx "  ok: Bootloader ist schon entsperrt" "  ok: bootloader already unlocked"
else
  [ "$(g ro.oem_unlock_supported)" = true ] || stopp "$(tx "Dieses Geraet erlaubt kein Entsperren." "This device does not allow unlocking.")"
  [ "$(g sys.oem_unlock_allowed)" = 1 ] || stopp "$(tx "„OEM-Entsperrung“ ist aus (Einstellungen › Entwickleroptionen). Einschalten, dann erneut starten." \
                                                     "“OEM unlocking” is off (Settings › Developer options). Turn it on, then start again.")"
  echo
  tx "  ACHTUNG: Entsperren LOESCHT ALLE DATEN auf dem Telefon (Kontakte, Nachrichten, Fotos, Apps)." \
     "  WARNING: unlocking ERASES ALL DATA on the phone (contacts, messages, photos, apps)."
  tx "  Vorher sichern, was du behalten willst. Fuer das MP02 ist keine Tastenkombination fuer Fastboot bekannt." \
     "  Back up what you want to keep first. No key combination for fastboot is known on the MP02."
  read -r -p "  $(tx "Zum Bestaetigen ENTSPERREN tippen:" "Type UNLOCK to confirm:") " x
  case "$x" in ENTSPERREN|UNLOCK) ;; *) tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; exit 0 ;; esac
  adb reboot bootloader </dev/null; fastboot_warten
  fastboot flashing get_unlock_ability 2>&1 | grep -q "get_unlock_ability: 1" || {
    fastboot reboot >/dev/null 2>&1; stopp "$(tx "Bootloader erlaubt das Entsperren nicht. Nichts veraendert." "The bootloader does not allow unlocking. Nothing changed.")"; }
  fastboot flashing unlock 2>&1 | tail -1
  tx "  Das Telefon loescht sich und startet neu (einige Minuten)." "  The phone erases itself and restarts (a few minutes)."
  tx "  Danach am Telefon: Ersteinrichtung durchgehen, 7× auf „Build-Nummer“, USB-Debugging an, Rechner immer erlauben." \
     "  Then on the phone: go through setup, tap “Build number” 7×, turn on USB debugging, always allow this computer."
  adb wait-for-device </dev/null
  adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' </dev/null
  [ "$(g ro.boot.flash.locked)" = 0 ] || stopp "$(tx "Bootloader nach dem Entsperren noch gesperrt." "Bootloader still locked after unlocking.")"
  tx "  ok: Bootloader entsperrt" "  ok: bootloader unlocked"
  akku_pruefen
fi

# --- Vollsicherung per lk2nd (nur wenn noch keine geprueft vorliegt) ---
mkdir -p "$SICHERUNG" "$ARB"
if [ -s "$SICHERUNG/pruefsummen.txt" ] && ( cd "$SICHERUNG" && _sha -c pruefsummen.txt >/dev/null 2>&1 ); then
  tx "  ok: Sicherung liegt schon vor" "  ok: backup already present"
  sicherung_neu=
else
  tx "  Sichere boot, recovery, system und vendor (etwa 5 Minuten) …" "  Backing up boot, recovery, system and vendor (about 5 minutes) …"
  adb reboot bootloader </dev/null; fastboot_warten; bootloader_vorbereiten
  for p in boot recovery vendor system; do
    fastboot fetch "$p" "$SICHERUNG/$p.img" >/dev/null 2>&1 || { fastboot reboot >/dev/null 2>&1; stopp "$(tx "Sichern von $p fehlgeschlagen. Nichts aufgespielt." "Backing up $p failed. Nothing was flashed.")"; }
    soll=$(( $(fastboot getvar "partition-size:$p" 2>&1 | awk -F': ' '/partition-size/{print $2; exit}') ))
    ist=$(wc -c < "$SICHERUNG/$p.img" | tr -d ' ')
    [ "$soll" -gt 0 ] && [ "$ist" = "$soll" ] || { fastboot reboot >/dev/null 2>&1; stopp "$(tx "$p.img hat $ist statt $soll Bytes. Nichts aufgespielt." "$p.img has $ist instead of $soll bytes. Nothing was flashed.")"; }
  done
  ( cd "$SICHERUNG" && _sha system.img vendor.img boot.img recovery.img > pruefsummen.txt )
  tx "  ok: Sicherung in $SICHERUNG/ (gut aufheben, sie ist der einzige Weg zurueck)" "  ok: backup in $SICHERUNG/ (keep it safe, it is the only way back)"
  sicherung_neu=1
fi
fs_sauber "$SICHERUNG/system.img" || { [ -n "${sicherung_neu:-}" ] && fastboot reboot >/dev/null 2>&1; stopp "$(tx "system.img der Sicherung ist nicht sauber lesbar. Nichts aufgespielt." "The backed-up system.img is not readable. Nothing was flashed.")"; }

# --- Installationssperre in der Kopie patchen (remowasheres Weg) ---
tx "  Patche die Installationssperre in der Kopie …" "  Patching the install gate in the copy …"
rm -rf "$ARB"; mkdir -p "$ARB/dequick" "$ARB/jar"
abbruch() { [ -n "$(fastboot devices 2>/dev/null)" ] && fastboot reboot >/dev/null 2>&1; stopp "$1"; }
"$DBG" -R "dump /framework/services.jar $ARB/services.jar" "$SICHERUNG/system.img" >/dev/null 2>&1
"$DBG" -R "dump /framework/oat/arm/services.vdex $ARB/services.vdex" "$SICHERUNG/system.img" >/dev/null 2>&1
[ -s "$ARB/services.jar" ] && [ -s "$ARB/services.vdex" ] || abbruch "$(tx "services.jar/vdex nicht im Abbild gefunden." "services.jar/vdex not found in the image.")"
"$VDEX" -i "$ARB/services.vdex" -o "$ARB/dequick" --ignore-crc-error >/dev/null 2>&1
dex=$(ls "$ARB"/dequick/*classes*.dex 2>/dev/null | head -1)
[ -s "$dex" ] || abbruch "$(tx "vdexExtractor lieferte keine dex-Datei." "vdexExtractor produced no dex file.")"
python3 -I "$U/patch_install_gate.py" "$dex" "$ARB/jar/classes.dex" || abbruch "$(tx "Sperre nicht eindeutig gefunden – anderes Abbild? Nichts aufgespielt." "Gate not found uniquely – different image? Nothing was flashed.")"
( cd "$ARB/jar" && unzip -o -q ../services.jar META-INF/MANIFEST.MF && zip -X -q services-patched.jar classes.dex META-INF/MANIFEST.MF ) \
  || abbruch "$(tx "services.jar liess sich nicht bauen." "Could not build services.jar.")"
DBG="$DBG" bash "$U/deploy_to_system.sh" "$SICHERUNG/system.img" "$ARB/jar/services-patched.jar" "$ARB/system-entsperrt.img" >/dev/null 2>&1 \
  || abbruch "$(tx "Das gepatchte system-Abbild liess sich nicht bauen. Nichts aufgespielt." "Could not build the patched system image. Nothing was flashed.")"
fs_sauber "$ARB/system-entsperrt.img" || abbruch "$(tx "Gepatchtes Abbild nicht sauber. Nichts aufgespielt." "Patched image not clean. Nothing was flashed.")"
tx "  ok: gepatchtes Abbild gebaut und geprueft" "  ok: patched image built and checked"

# --- Aufspielen ---
if [ -z "$(fastboot devices 2>/dev/null)" ]; then adb reboot bootloader </dev/null; fastboot_warten; bootloader_vorbereiten
else fastboot getvar product 2>&1 | grep -q lk2nd || bootloader_vorbereiten; fi
fastboot flash system "$ARB/system-entsperrt.img" || stopp "$(tx "Aufspielen fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh starten." \
                                                              "Flashing failed. Do NOT restart the phone, keep the cable in, run zurueck.sh.")"
fastboot reboot >/dev/null 2>&1
tx "  Erster Start dauert laenger (das System uebersetzt sich neu) …" "  First start takes longer (the system recompiles) …"
adb wait-for-device </dev/null
adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' </dev/null
case "$(adb install -r apps/helfer.apk </dev/null 2>&1)" in
  *Success*) tx "  ✓ Entsperrt: Apps lassen sich jetzt installieren. Weiter mit dem Assistenten." "  ✓ Unlocked: apps can be installed now. Continue with the assistant." ;;
  *) stopp "$(tx "Test-Installation schlug fehl. Telefon laeuft; Sicherung liegt in $SICHERUNG/." "Test install failed. The phone runs; your backup is in $SICHERUNG/.")" ;;
esac
