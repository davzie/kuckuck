#!/bin/bash
# kuckuck – Rueckweg zu Punkts System aus der eigenen Sicherung (MP02).
# Spielt system, vendor und boot aus sicherung/ zurueck UND loescht in derselben Fastboot-Sitzung userdata und cache.
# Nur system/vendor allein zurueckzuspielen kann eine Neustartschleife ausloesen: Die Daten von kuckuck passen dann
# nicht mehr zum System, und ohne laufendes Android kommt ein MP02 nicht mehr in Fastboot (keine bekannte Tastenkombination).
set -uo pipefail
cd "$(dirname "$0")"
[ -d tools ] && export PATH="$PWD/tools:$PATH"
. ./gemeinsam.sh
. ./aussehen.sh
. ./sicher.sh

titel "kuckuck · zurueck zu Punkts System" "kuckuck · Back to Punkt's system" \
      "Spielt deine Sicherung aus sicherung/ zurueck und loescht alle Daten." "Restores your backup from sicherung/ and erases all data."
sicherung_pruefen
[ -f lk2nd.img ] || stopp "lk2nd.img fehlt / missing"

if im_bootloader; then
  ok "Telefon ist schon im Bootloader" "The phone is already in the bootloader"
else
  telefon_warten 20
  ist_mp02 || stopp "$(tx "Kein MP02 angeschlossen." "No MP02 connected.")"
  ok "MP02 verbunden" "MP02 connected"
  akku_pruefen; oem_pruefen_android
fi

kasten "$C_R" \
  "$(tx "ACHTUNG: Danach ist das Telefon wie neu. Alle Daten darauf werden geloescht" \
        "WARNING: Afterwards the phone is like new. All data on it is erased")" \
  "$(tx "(Kontakte, Nachrichten, Fotos, Einstellungen, alle Apps). Das laesst sich nicht rueckgaengig machen." \
        "(contacts, messages, photos, settings, all apps). This cannot be undone.")" \
  "$(tx "Waehrend des Zurueckspielens Kabel und Telefon nicht beruehren." "Do not touch the cable or the phone while restoring.")"
read -r -p "  $(tx "Zum Bestaetigen LOESCHEN tippen:" "Type ERASE to confirm:") " x
case "$x" in LOESCHEN|ERASE) ;; *) tx "  Abgebrochen, nichts veraendert." "  Cancelled, nothing changed."; exit 0 ;; esac

if ! im_bootloader; then
  adb reboot bootloader </dev/null >/dev/null 2>&1
  warte_bis 60 "$(tx "Starte in den Bootloader" "Restarting into the bootloader")" im_bootloader \
    || stopp "$(tx "Bootloader nicht erreicht. Telefon startet normal weiter, nichts veraendert." "Bootloader not reached. The phone keeps starting normally, nothing changed.")"
  sleep 2
fi
bootloader_vorbereiten
trap '' INT     # mitten im Zurueckspielen kein Strg+C
for p in boot system vendor; do
  laeuft "$(tx "Spiele $p zurueck" "Restoring $p")" fastboot flash "$p" "$SICHERUNG/$p.img" \
    || { log_zeigen; stopp "$(tx "$p fehlgeschlagen. Telefon NICHT neu starten, Kabel stecken lassen, zurueck.sh erneut starten." \
                                 "$p failed. Do NOT restart the phone, keep the cable in, run zurueck.sh again.")"; }
  ok "$p zurueckgespielt ($(zeit "$LAUF_ZEIT"))" "$p restored ($(zeit "$LAUF_ZEIT"))"
done
laeuft "$(tx "Loesche userdata" "Erasing userdata")" fastboot erase userdata \
  || { log_zeigen; stopp "$(tx "Loeschen fehlgeschlagen. Telefon NICHT neu starten, zurueck.sh erneut starten." "Erase failed. Do NOT restart the phone, run zurueck.sh again.")"; }
fastboot erase cache >/dev/null 2>&1
ok "Daten geloescht" "Data erased"
trap - INT
fastboot reboot >/dev/null 2>&1
echo
ok "Fertig: Punkts System ist zurueck." "Done: Punkt's system is back."
erklaer "Der erste Start dauert bis zu 10 Minuten und kann kurz ueber die Wiederherstellung laufen." \
        "The first start takes up to 10 minutes and may briefly pass through recovery."
echo
