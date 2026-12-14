#!/bin/bash
# Ersetzt classes.dex einer System-App im Systemabbild, OHNE die Signatur anzufassen.
# Trick: Android 8.1 prüft System-Apps beim Start nur neu, wenn sich Pfad oder Änderungszeit der APK ändern;
# sonst nimmt es die gespeicherten Zertifikate. Wir behalten Name, Datum (2008-12-31), Rechte und SELinux-Etikett.
# Aufruf: dexwechsel.sh <Pfad im Abbild, z. B. /priv-app/SimLauncher/SimLauncher.apk> <neue classes.dex> <abbild.img>
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/sbin:/sbin:$PATH
P=$1; DEX=$2; IMG=$3
W=$(mktemp -d)
debugfs -R "dump $P $W/orig.apk" "$IMG" >/dev/null 2>&1
MT=$(debugfs -R "stat $P" "$IMG" 2>/dev/null | awk '/ mtime:/{print $2}' | cut -d: -f1)
cp "$W/orig.apk" "$W/neu.apk"
mkdir -p "$W/z" && cp "$DEX" "$W/z/classes.dex"
(cd "$W/z" && zip -q -X "$W/neu.apk" classes.dex)   # wie im Original komprimiert
# zip verschiebt die unkomprimierten Eintraege (resources.arsc): wieder auf 4 Byte ausrichten, sonst kein mmap (mehr RAM)
ZA=$(command -v zipalign || ls "${ANDROID_SDK:-$(dirname "$0")/../sdk}"/build-tools/*/zipalign 2>/dev/null | tail -1 || true)
if [ -n "$ZA" ]; then "$ZA" -f -p 4 "$W/neu.apk" "$W/neu_a.apk" && mv "$W/neu_a.apk" "$W/neu.apk"
else echo "WARNUNG: zipalign nicht gefunden – APK bleibt unausgerichtet" >&2; fi
printf 'u:object_r:system_file:s0\0' > "$W/sel.bin"
cat > "$W/cmd" <<EOF
rm $P
write $W/neu.apk $P
sif $P mode 0100644
sif $P uid 0
sif $P gid 0
sif $P mtime $MT
sif $P ctime $MT
sif $P atime $MT
ea_set -f $W/sel.bin $P security.selinux
EOF
debugfs -w -f "$W/cmd" "$IMG" > "$W/debugfs.log" 2>&1 || true
# Pruefen statt hoffen: Datei zuruecklesen und mit neu.apk vergleichen (z. B. Abbild voll -> rm ging, write nicht)
rm -f "$W/zurueck.apk"
debugfs -R "dump $P $W/zurueck.apk" "$IMG" >/dev/null 2>&1 || true
if ! cmp -s "$W/neu.apk" "$W/zurueck.apk"; then
  echo "FEHLER: $P im Abbild stimmt nicht mit der neuen APK ueberein – Abbild NICHT flashen" >&2
  cat "$W/debugfs.log" >&2
  exit 1
fi
debugfs -R "stat $P" "$IMG" 2>/dev/null | grep -E 'Size:| mtime:'
echo "OK $P ($MT)"
# Hinweis: neue classes.dex macht vorhandene oat/*.odex ungueltig; dann einmal am Kabel uebersetzen lassen
# (adb shell cmd package compile -m speed -f <paket>), damit das nicht beim naechsten Start den Akku belastet.
