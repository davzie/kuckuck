#!/bin/bash
# Baut die neue Startanimation (die Taube fliegt frei) als bootanimation.zip.
# Die Zeichnung ist eigene Arbeit (extern/boot/taube.py); den Ton (Gurren, part1/audio.wav) liefert Punkts
# Original-Startanimation – die liegt NICHT im Repo, sondern wird vom EIGENEN Telefon gelesen.
#
# Aufruf: sys/taube_bauen.sh [original-bootanimation.zip]
#   ohne Argument: holt /system/media/bootanimation.zip per adb vom angeschlossenen MP02
# Ergebnis: sys/build/bootanimation.zip  (danach: sys/taube.sh <system.img>)
# Braucht: adb, unzip, zip, python3 mit cairocffi (pip install cairocffi; dazu die Cairo-Bibliothek,
#          macOS: brew install cairo · Debian/Ubuntu: apt install libcairo2)
set -euo pipefail
S="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$S/.." && pwd)"
OUT="$S/build/bootanimation.zip"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
if [ -n "${1:-}" ]; then cp "$1" "$W/original.zip"
else
  command -v adb >/dev/null || { echo "adb fehlt" >&2; exit 1; }
  adb pull /system/media/bootanimation.zip "$W/original.zip" >/dev/null || { echo "Konnte /system/media/bootanimation.zip nicht vom Telefon holen (USB-Debugging an?)" >&2; exit 1; }
fi
mkdir -p "$W/original" && unzip -q "$W/original.zip" -d "$W/original"
[ -f "$W/original/part1/audio.wav" ] || { echo "part1/audio.wav fehlt in der Original-Startanimation" >&2; exit 1; }
python3 -I "$ROOT/extern/boot/taube.py" "$W/neu" "$W/original"
# Android verlangt ein unkomprimiertes ZIP (zip -0); desc.txt zuerst
mkdir -p "$S/build"; rm -f "$OUT"
(cd "$W/neu" && zip -0 -q -X "$OUT" desc.txt && zip -0 -q -X -r "$OUT" part0 part1 part2 part3)
[ "$(unzip -Z1 "$OUT" | sed -n 1p)" = desc.txt ] || { echo "desc.txt steht nicht am Anfang" >&2; exit 1; }
echo "OK $OUT"
