#!/bin/bash
# MP02 Rebirth – Einrichtungsassistent (macOS/Linux). Inoffiziell, nicht von Punkt.
# Fuehrt Schritt fuer Schritt durch alles; jeder Schritt fragt vorher. Abbrechen jederzeit mit Strg+C,
# erneut starten setzt fort (fertige Apps werden einfach erneut eingespielt).
set -uo pipefail
cd "$(dirname "$0")"
G=$'\e[38;5;114m'; D=$'\e[2m'; A=$'\e[0m'
schritt() { echo; echo "${G}● $1${A}"; }
frage() { read -r -p "  $1 [j/n] " x; [ "$x" = j ] || [ "$x" = J ]; }
weiter() { read -r -p "${D}  Enter = weiter ${A}" _; }
stopp() { echo "  ✕ $1"; exit 1; }
. ./gemeinsam.sh   # App-Liste (apps.txt), Berechtigungen, Einstellungen – dieselben wie einrichten.sh im Repo
PAUSE=${PAUSE:-120}

clear; cat <<'TXT'

   MP02 Rebirth – Einrichtung

   Dauer: etwa 45 Minuten. Das Telefon bleibt am Kabel, du musst es nicht bedienen,
   ausser wenn der Assistent darum bittet. Apps kommen einzeln mit Pausen aufs
   Telefon, damit der alte Akku keine Lastspitzen sieht.

TXT
weiter

schritt "1/8  Werkzeug pruefen"
if ! command -v adb >/dev/null; then
  if command -v brew >/dev/null && frage "adb fehlt. Jetzt mit Homebrew installieren?"; then brew install android-platform-tools || stopp "Installation fehlgeschlagen"
  else stopp "adb fehlt. Mac: brew install android-platform-tools · Linux: sudo apt install adb"; fi
fi
echo "  ok"

schritt "2/8  Telefon verbinden"
cat <<'TXT'
  Am MP02:  Einstellungen › Info › 7× „Build-Nummer“ → Entwickleroptionen an
            Einstellungen › System › Entwickleroptionen › „USB-Debugging“ an
  Kabel direkt an den Rechner. Auf dem Telefon „Zulassen“ bestaetigen.
  Mac: Fragt er, ob das Zubehoer verbunden werden darf → „Erlauben“.
TXT
echo "  Warte auf das Telefon …"
adb wait-for-device
modell=$(adb shell getprop ro.product.model | tr -d '\r')
case "$modell" in *MP02*|*mp02*) echo "  ok: $modell" ;; *) stopp "Gefunden: '$modell' – kein MP02." ;; esac
adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'

schritt "3/8  Akku"
lvl=$(adb shell dumpsys battery | awk '/level/{print $2; exit}' | tr -d '\r')
echo "  Akku: ${lvl:-?} %"
[ "${lvl:-0}" -lt 60 ] && stopp "Bitte erst auf mindestens 60 % laden, dann neu starten."

schritt "4/8  System-Reparaturen (optional, fuer Fortgeschrittene)"
if [ -f system.img ] && [ -f lk2nd.img ]; then
  echo "  system.img gefunden. Voraussetzung: entsperrter Bootloader und eine eigene Sicherung."
  if frage "System jetzt aufspielen? (Telefon startet dabei neu)"; then
    adb reboot bootloader; sleep 8
    fastboot boot lk2nd.img; sleep 12
    fastboot flash system system.img || stopp "Aufspielen fehlgeschlagen – eigene Sicherung genauso zurueckspielen."
    fastboot reboot
    echo "  Warte auf den Neustart …"; adb wait-for-device
    adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
  fi
else
  echo "  Uebersprungen (kein system.img neben dem Assistenten). Siehe ANLEITUNG-SYSTEM.md."
fi

schritt "5/8  Apps aufspielen (je ${PAUSE} s Pause)"
up() { adb shell cat /proc/uptime 2>/dev/null | cut -d. -f1; }
while [ "$(up)" -lt 300 ] 2>/dev/null; do echo "  Telefon kommt nach dem Start zur Ruhe …"; sleep 30; done
# Reihenfolge: AnkiDroid (Voraussetzung fuer Anki), dann die Apps wie in apps.txt; was im Paket fehlt, wird uebersprungen
dateien=""
for f in apps/0_*.apk; do [ -f "$f" ] && dateien="$dateien $f"; done
for a in $(namen); do [ -f "apps/$a.apk" ] && dateien="$dateien apps/$a.apk"; done
for f in $dateien; do
  n=$(basename "$f" .apk); vor=$(up)
  printf "  %-12s " "$n"; adb install -r "$f" 2>&1 </dev/null | tail -1
  sleep "$PAUSE"
  nach=$(up); { [ -z "$nach" ] || [ "$nach" -lt "$vor" ]; } && stopp "Telefon ist neu gestartet. 5 Minuten warten und den Assistenten erneut starten."
done

schritt "6/8  Berechtigungen"
rechte_vergeben
echo "  ok"

schritt "7/8  Einstellungen"
einstellungen_setzen
echo "  ok"

schritt "8/8  Neue Startseite, Telefon und Nachrichten als Standard"
if frage "Startbildschirm, Telefon und Nachrichten von MP02 Rebirth verwenden?"; then
  standard_setzen
  if frage "Punkts alte Apps (Startbildschirm, Telefon, SMS, Kontakte, Uhr, Notizen, Kalender) ausblenden? Rueckgaengig mit deinstallieren.sh"; then
    punkt_ausblenden
  fi
fi

echo; echo "${G}  Fertig.${A}"
cat <<'TXT'
  Tipp: Helfer › Tastenhilfe einschalten, solange du die Tasten lernst.
  Sicherheit: Wenn alles laeuft, USB-Debugging wieder ausschalten.
  Rueckgaengig: deinstallieren.sh
TXT
