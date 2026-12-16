#!/bin/bash
# Spielt overlay/vendor-patched.img per lk2nd auf (Übersetzungen + System-Overlay). Rückfall: backup/vendor.img genauso flashen.
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:$PATH
cd ~/Projects/mp02
IMG=${1:-overlay/vendor-patched.img}
L=overlay/vendor_flash.log; : > $L
e2fsck -fn "$IMG" 2>&1 | tail -1 >> $L
adb reboot bootloader >> $L 2>&1
for i in $(seq 1 30); do fastboot devices | grep -q fastboot && break; sleep 1; done
fastboot boot lk2nd-mp02.img >> $L 2>&1
sleep 6
for i in $(seq 1 30); do fastboot getvar product 2>&1 | grep -q lk2nd && break; sleep 1; done
fastboot flash vendor "$IMG" >> $L 2>&1 && echo FLASH_OK >> $L || echo FLASH_FAIL >> $L
fastboot reboot >> $L 2>&1
echo FERTIG >> $L
