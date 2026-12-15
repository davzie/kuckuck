#!/bin/bash
# Baut das Startbild von kuckuck neu: extern/boot/bootanimation.zip (Bilder aus extern/boot/kuckuck.py; den Ton setzt sys/startbild.sh vom eigenen Telefon ein).
# Noetig nur nach Aenderungen an der Zeichnung; das fertige ZIP liegt im Repo und im Paket.
# Braucht: zip, python3 mit pycairo oder cairocffi (pip install pycairo; Mac vorher: brew install cairo pkg-config).
# Aufruf: sys/startbild_bauen.sh [kontaktbogen.png]
set -euo pipefail
S="$(cd "$(dirname "$0")" && pwd)"; B="$S/../extern/boot"; OUT="$B/bootanimation.zip"
T=$(mktemp -d)
python3 "$B/kuckuck.py" "$T/neu" ${1:+"$1"} >/dev/null
# Android verlangt ein unkomprimiertes ZIP (zip -0); desc.txt zuerst
(cd "$T/neu" && zip -0 -q -X "$T/b.zip" desc.txt && zip -0 -q -X -r "$T/b.zip" part0 part1 part2)
[ "$(unzip -Z1 "$T/b.zip" | sed -n 1p)" = desc.txt ] || { echo "desc.txt steht nicht am Anfang" >&2; exit 1; }
cp "$T/b.zip" "$OUT"
echo "OK $OUT"
