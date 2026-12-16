#!/bin/bash
# kuckuck – Rueckweg zu Punkts System aus der eigenen Sicherung (MP02).
# Spielt system, vendor und boot aus sicherung/ zurueck UND loescht in derselben Fastboot-Sitzung userdata und cache.
# Nur system/vendor allein zurueckzuspielen kann eine Neustartschleife ausloesen: Die Daten von kuckuck passen dann
# nicht mehr zum System, und ohne laufendes Android kommt ein MP02 nicht mehr in Fastboot (keine bekannte Tastenkombination).
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
stopp() { echo "  ✕ $1"; exit 1; }
. ./sicher.sh

tx "kuckuck – zurueck zu Punkts System" "kuckuck – back to Punkt's system"
sicherung_pruefen
[ -f lk2nd.img ] || stopp "lk2nd.img fehlt / missing"

if [ -n "$(fastboot devices 2>/dev/null)" ]; then
  tx "  Telefon ist schon im Bootloader." "  Phone is already in the bootloader."
else
  tx "  Warte auf das Telefon (USB-Debugging an) …" "  Waiting for the phone (USB debugging on) …"
  adb wait-for-device </dev/null
  ist_mp02 || stopp "$(tx "Kein MP02 angeschlossen." "No MP02 connected.")"
  akku_pruefen; oem_pruefen_android
fi

echo
tx "  ACHTUNG: Danach ist das Telefon wie neu. Alle Daten darauf werden geloescht" \
   "  WARNING: Afterwards the phone is like new. All data on it is erased"
tx "  (Kontakte, Nachrichten, Fotos, Einstellungen, alle Apps). Das laesst sich nicht rueckgaengig machen." \
   "  (contacts, messages, photos, settings, all apps). This cannot be undone."
read -r -p "  $(tx "Zum Bestaetigen LOESCHEN tippen:" "Type ERASE to confirm:") " x
case "$x" in LOESCHEN|ERASE) ;; *) tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; exit 0 ;; esac

[ -n "$(fastboot devices 2>/dev/null)" ] || { adb reboot bootloader </dev/null; fastboot_warten; }
bootloader_vorbereiten
for p in boot system vendor; do
  tx "  Spiele $p zurueck …" "  Restoring $p …"
  fastboot flash "$p" "$SICHERUNG/$p.img" || stopp "$(tx "$p fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh erneut starten." \
                                                       "$p failed. Do NOT restart the phone, keep the cable in, run zurueck.sh again.")"
done
tx "  Loesche userdata und cache …" "  Erasing userdata and cache …"
fastboot erase userdata || stopp "$(tx "Loeschen fehlgeschlagen. Telefon NICHT neu starten, zurueck.sh erneut starten." "Erase failed. Do NOT restart the phone, run zurueck.sh again.")"
fastboot erase cache >/dev/null 2>&1
fastboot reboot
tx "  Fertig. Der erste Start dauert bis zu 10 Minuten und kann kurz ueber die Wiederherstellung laufen." \
   "  Done. The first start takes up to 10 minutes and may briefly pass through recovery."
