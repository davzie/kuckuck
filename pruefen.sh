#!/bin/bash
# Baut alle eigenen Apps und prueft sie: Java-Compiler mit allen Warnungen, optional SpotBugs. Ergebnis: pruefung.txt
#   SPOTBUGS=<pfad zu spotbugs/bin/spotbugs>  (optional; ohne nur Compiler-Warnungen)
M="$(cd "$(dirname "$0")" && pwd)"
LISTE=$M/apps.txt; . "$M/release/gemeinsam.sh"
. "$M/common/bau.sh"    # SDK, JAR, LAMBDA, Schluessel
SB="${SPOTBUGS:-}"
AUX="$JAR:$M/tickets/libs/zxing-core.jar"
APPS=$(namen)   # alle Apps aus apps.txt
OUT=$M/pruefung.txt; : > "$OUT"
for a in $APPS; do
  (baue "$a" "$M" >/dev/null 2>&1) || echo "BAUFEHLER $a" >> "$OUT"
done
T=$(mktemp -d)
for a in $APPS; do
  echo "== $a" >> "$OUT"
  mkdir -p "$T/$a"
  javac -source 8 -target 8 -Xlint:all,-options,-deprecation -encoding UTF-8 \
    -bootclasspath "$LAMBDA:$JAR" -cp "$M/tickets/libs/zxing-core.jar" -d "$T/$a" \
    $(find "$M/$a/src" "$M/$a/build/gen" "$M/common" -name '*.java') 2>&1 | grep -E 'warning|error' >> "$OUT"
  if [ -n "$SB" ]; then "$SB" -textui -effort:max -medium -auxclasspath "$AUX" "$M/$a/build/classes" 2>/dev/null >> "$OUT"; fi
done
rm -rf "$T"
echo FERTIG >> "$OUT"
