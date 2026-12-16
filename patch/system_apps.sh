#!/bin/bash
# Legt eigene Apps fest ins Systemabbild (system-patched.img):
#  - Helfer als privilegierte System-App (darf dann mobile Daten fuer den Ruhemodus schalten)
# Danach mit lk2nd aufspielen (siehe system_nobide.sh). Sicherung: system-patched-mitbide.img / backup/system.img
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:$PATH
M=~/Projects/mp02
I=$M/patch/system-patched.img
printf 'u:object_r:system_file:s0\0' > /tmp/sysfile.bin
C=/tmp/sysapps.txt
cat > $C <<EOF
mkdir /priv-app/Helfer
sif /priv-app/Helfer mode 040755
ea_set -f /tmp/sysfile.bin /priv-app/Helfer security.selinux
rm /priv-app/Helfer/Helfer.apk
write $M/helfer/build/helfer.apk /priv-app/Helfer/Helfer.apk
sif /priv-app/Helfer/Helfer.apk mode 0100644
sif /priv-app/Helfer/Helfer.apk uid 0
sif /priv-app/Helfer/Helfer.apk gid 0
ea_set -f /tmp/sysfile.bin /priv-app/Helfer/Helfer.apk security.selinux
EOF
debugfs -w -f $C $I >/dev/null 2>&1
debugfs -R 'ls -l /priv-app/Helfer' $I 2>/dev/null
e2fsck -fn $I 2>&1 | tail -1
