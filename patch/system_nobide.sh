#!/bin/bash
# Entfernt BlackBerryBide.apk aus dem Systemabbild und spielt es per lk2nd auf.
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:$PATH
cd ~/Projects/mp02
L=patch/flash_nobide.log; : > $L
[ -f patch/system-patched-mitbide.img ] || cp patch/system-patched.img patch/system-patched-mitbide.img
debugfs -w -R 'rm /priv-app/BlackBerryBide/BlackBerryBide.apk' patch/system-patched.img >> $L 2>&1
debugfs -R 'ls /priv-app/BlackBerryBide' patch/system-patched.img >> $L 2>&1
e2fsck -fn patch/system-patched.img 2>&1 | tail -1 >> $L
adb reboot bootloader >> $L 2>&1
for i in $(seq 1 30); do fastboot devices | grep -q fastboot && break; sleep 1; done
fastboot boot lk2nd-mp02.img >> $L 2>&1
sleep 6
for i in $(seq 1 30); do fastboot getvar product 2>&1 | grep -q lk2nd && break; sleep 1; done
fastboot flash system patch/system-patched.img >> $L 2>&1 && echo FLASH_OK >> $L || echo FLASH_FAIL >> $L
fastboot reboot >> $L 2>&1
echo FERTIG >> $L
