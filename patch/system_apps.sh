#!/bin/bash
# Legt eigene Apps fest ins Systemabbild (Kopie der Sicherung des EIGENEN Telefons):
#  - Helfer als privilegierte System-App (darf dann mobile Daten fuer den Ruhemodus schalten)
# Aufruf: patch/system_apps.sh <system.img>   (vorher helfer/build.sh)   danach: sys/system_flash.sh <system.img>
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/sbin:/sbin:$PATH
M="$(cd "$(dirname "$0")/.." && pwd)"
I=${1:?system.img angeben}
[ -f "$M/helfer/build/helfer.apk" ] || { echo "helfer/build/helfer.apk fehlt (erst helfer/build.sh)" >&2; exit 1; }
SELF=$(mktemp); printf 'u:object_r:system_file:s0\0' > $SELF
C=$(mktemp)
cat > $C <<EOF
mkdir /priv-app/Helfer
sif /priv-app/Helfer mode 040755
ea_set -f $SELF /priv-app/Helfer security.selinux
rm /priv-app/Helfer/Helfer.apk
write $M/helfer/build/helfer.apk /priv-app/Helfer/Helfer.apk
sif /priv-app/Helfer/Helfer.apk mode 0100644
sif /priv-app/Helfer/Helfer.apk uid 0
sif /priv-app/Helfer/Helfer.apk gid 0
ea_set -f $SELF /priv-app/Helfer/Helfer.apk security.selinux
EOF
debugfs -w -f $C "$I" >/dev/null 2>&1
debugfs -R 'ls -l /priv-app/Helfer' "$I" 2>/dev/null
e2fsck -fn "$I" 2>&1 | tail -1
