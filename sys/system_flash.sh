#!/bin/bash
# Spielt ein Systemabbild per lk2nd auf. Rückfall: patch/system-patched.img (Stand 12.12.) genauso flashen.
# Bricht ab (ohne zu flashen), wenn das Abbild Fehler hat, der Akku zu leer ist oder lk2nd nicht antwortet.
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:$PATH
cd ~/Projects/mp02
IMG=${1:?Abbild angeben}
L=overlay/system_flash.log; : > $L
stopp() { echo "ABBRUCH: $1" | tee -a $L; exit 1; }
[ -f "$IMG" ] || stopp "$IMG fehlt"
# Dateisystem pruefen: jeder Fehler (Rueckgabe ungleich 0) heisst nicht flashen – sonst droht eine Startschleife
e2fsck -fn "$IMG" >> $L 2>&1; rc=$?
[ $rc -eq 0 ] || stopp "e2fsck meldet Fehler (Code $rc) – Abbild nicht geflasht"
# Akku: Flashen und Neustart sind die groessten Lastspitzen
a=$(adb shell dumpsys battery 2>/dev/null | awk '/level/{print $2; exit}' | tr -d '\r')
[ "${a:-0}" -ge "${MIN_AKKU:-50}" ] || stopp "Akku ${a:-?} % (mindestens ${MIN_AKKU:-50} %)"
adb reboot bootloader >> $L 2>&1
ok=; for i in $(seq 1 30); do fastboot devices | grep -q fastboot && { ok=1; break; }; sleep 1; done
[ -n "$ok" ] || stopp "Bootloader nicht erreicht"
fastboot boot lk2nd-mp02.img >> $L 2>&1
sleep 6
ok=; for i in $(seq 1 30); do fastboot getvar product 2>&1 | grep -q lk2nd && { ok=1; break; }; sleep 1; done
[ -n "$ok" ] || { fastboot reboot >> $L 2>&1; stopp "lk2nd meldet sich nicht – nichts geflasht, Telefon neu gestartet"; }
fastboot flash system "$IMG" >> $L 2>&1 && echo FLASH_OK >> $L || echo FLASH_FAIL >> $L
fastboot reboot >> $L 2>&1
echo FERTIG >> $L
grep -q FLASH_OK $L
