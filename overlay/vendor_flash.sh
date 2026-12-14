#!/bin/bash
# Spielt overlay/vendor-patched.img per lk2nd auf (Übersetzungen + System-Overlay). Rückfall: die eigene Sicherung
# (backup/vendor.img) genauso flashen. lk2nd-Abbild: LK2ND=<pfad> (Standard: lk2nd-mp02.img im Repo-Ordner).
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/sbin:/sbin:$PATH
cd "$(dirname "$0")/.."
LK2ND="${LK2ND:-lk2nd-mp02.img}"
[ -f "$LK2ND" ] || { echo "lk2nd-Abbild fehlt: $LK2ND" >&2; exit 1; }
IMG=${1:-overlay/vendor-patched.img}
L=overlay/vendor_flash.log; : > $L
e2fsck -fn "$IMG" 2>&1 | tail -1 >> $L
adb reboot bootloader >> $L 2>&1
for i in $(seq 1 30); do fastboot devices | grep -q fastboot && break; sleep 1; done
fastboot boot "$LK2ND" >> $L 2>&1
sleep 6
for i in $(seq 1 30); do fastboot getvar product 2>&1 | grep -q lk2nd && break; sleep 1; done
fastboot flash vendor "$IMG" >> $L 2>&1 && echo FLASH_OK >> $L || echo FLASH_FAIL >> $L
fastboot reboot >> $L 2>&1
echo FERTIG >> $L
