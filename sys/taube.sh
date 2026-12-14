#!/bin/bash
# Setzt die neue Startanimation (Taube fliegt frei) in das Systemabbild des EIGENEN Telefons.
# Aufruf: sys/taube.sh <system.img>   danach: sys/system_flash.sh <system.img>
# Die Animation baut sys/taube_bauen.sh (aus taube.py und dem Ton der Original-Animation des eigenen Telefons);
# fehlt sys/build/bootanimation.zip, wird sie hier zuerst gebaut. Eigene Datei: ZIP=<pfad> sys/taube.sh <img>
# Rechte, Besitzer und SELinux-Etikett bleiben wie beim Original.
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/sbin:/sbin:$PATH
IMG=${1:?system.img angeben}
S="$(cd "$(dirname "$0")" && pwd)"
ZIP=${ZIP:-$S/build/bootanimation.zip}
[ -f "$ZIP" ] || bash "$S/taube_bauen.sh"
[ -f "$ZIP" ] || { echo "bootanimation.zip fehlt"; exit 1; }
P=/media/bootanimation.zip
debugfs -R "stat $P" "$IMG" >/dev/null 2>&1 || { echo "$P nicht im Abbild"; exit 1; }
debugfs -w -R "rm $P" "$IMG" >/dev/null 2>&1
debugfs -w -R "write $ZIP $P" "$IMG" >/dev/null 2>&1
SEL=$(mktemp); printf 'u:object_r:system_file:s0\0' > "$SEL"
debugfs -w -f - "$IMG" >/dev/null 2>&1 <<E
sif $P mode 0100644
sif $P uid 0
sif $P gid 0
ea_set -f $SEL $P security.selinux
E
e2fsck -fn "$IMG" >/dev/null 2>&1 || { echo "Abbild beschaedigt – NICHT aufspielen"; exit 1; }
echo "OK Taube in $IMG"
