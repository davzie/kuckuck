#!/bin/bash
# Baut vendor-patched.img aus der Sicherung des EIGENEN Telefons neu:
#  - alle Overlays aus out/ fest in /overlay (Uebersetzungen, System-Einstellungen)
#  - optional AUDIO=1: USB-Headsets beim Telefonieren + Rauschunterdrueckung mit Rueckmikrofon (audio_patch.py)
set -euo pipefail
# Aufruf: overlay/vendor_build.sh <eigene Sicherung vendor.img>   (Standard: backup/vendor.img)
#         danach: overlay/vendor_flash.sh
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/sbin:/sbin:$PATH
O="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$O/.." && pwd)"
SICHERUNG="${1:-$ROOT/backup/vendor.img}"
[ -f "$SICHERUNG" ] || { echo "Sicherung fehlt: $SICHERUNG" >&2; exit 1; }
cd "$O"
cp "$SICHERUNG" vendor-patched.img
printf 'u:object_r:vendor_overlay_file:s0\0' > /tmp/sel.bin
printf 'u:object_r:vendor_configs_file:s0\0' > /tmp/selcfg.bin
printf 'u:object_r:vendor_file:s0\0' > /tmp/selfile.bin
C=/tmp/vcmds.txt; : > $C
for f in out/*.apk; do
  n=$(basename "$f" .apk); d=MP02DE_${n##*.}
  cat >> $C <<EOF
mkdir /overlay/$d
sif /overlay/$d mode 040755
sif /overlay/$d gid 2000
ea_set -f /tmp/sel.bin /overlay/$d security.selinux
write $f /overlay/$d/$d.apk
sif /overlay/$d/$d.apk mode 0100644
sif /overlay/$d/$d.apk uid 0
sif /overlay/$d/$d.apk gid 0
ea_set -f /tmp/sel.bin /overlay/$d/$d.apk security.selinux
EOF
done
if [ "${AUDIO:-0}" = 1 ]; then
  W=/tmp/audio_patch; rm -rf $W; mkdir -p $W
  debugfs -R "dump /etc/audio_policy_configuration.xml $W/apc.xml" vendor-patched.img >/dev/null 2>&1
  debugfs -R "dump /build.prop $W/build.prop" vendor-patched.img >/dev/null 2>&1
  python3 -I "$O/audio_patch.py" $W/apc.xml $W/apc_neu.xml
  python3 -I "$O/audio_patch.py" --prop $W/build.prop $W/build_neu.prop
  xmllint --noout $W/apc_neu.xml
  cat >> $C <<EOF
rm /etc/audio_policy_configuration.xml
write $W/apc_neu.xml /etc/audio_policy_configuration.xml
sif /etc/audio_policy_configuration.xml mode 0100644
ea_set -f /tmp/selcfg.bin /etc/audio_policy_configuration.xml security.selinux
rm /build.prop
write $W/build_neu.prop /build.prop
sif /build.prop mode 0100644
ea_set -f /tmp/selfile.bin /build.prop security.selinux
EOF
fi
debugfs -w -f $C vendor-patched.img >/dev/null 2>&1
debugfs -R 'ls /overlay' vendor-patched.img 2>/dev/null | tr -s ' ' '\n' | grep MP02DE
[ "${AUDIO:-0}" = 1 ] && debugfs -R 'cat /build.prop' vendor-patched.img 2>/dev/null | grep fluencetype
e2fsck -fn vendor-patched.img 2>&1 | tail -1
