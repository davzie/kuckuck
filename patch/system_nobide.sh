#!/bin/bash
# Entfernt den BlackBerry-Pruefdienst (BlackBerryBide.apk) aus einem Systemabbild des EIGENEN Telefons.
# Aufruf: patch/system_nobide.sh <system.img>   danach: sys/system_flash.sh <system.img>
# Vorher eine unveraenderte Sicherung aufheben – sie ist der Rueckweg.
set -euo pipefail
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/usr/sbin:/sbin:$PATH
I=${1:?system.img angeben}
debugfs -w -R 'rm /priv-app/BlackBerryBide/BlackBerryBide.apk' "$I"
debugfs -R 'ls /priv-app/BlackBerryBide' "$I"
e2fsck -fn "$I" 2>&1 | tail -1
