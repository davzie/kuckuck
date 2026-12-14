#!/bin/bash
# Spielt ein Systemabbild per lk2nd auf. Rückfall: die eigene Sicherung (system.img) genauso flashen.
# Bricht ab (ohne zu flashen), wenn das Abbild Fehler hat, der Akku zu leer ist oder lk2nd nicht antwortet.
# Aufruf: sys/system_flash.sh <abbild.img>    lk2nd-Abbild: LK2ND=<pfad> (Standard: lk2nd-mp02.img im Repo-Ordner)
export PATH=/opt/homebrew/opt/e2fsprogs/sbin:/opt/homebrew/bin:/usr/sbin:/sbin:$PATH
IMG=$(cd "$(dirname "${1:?Abbild angeben}")" && pwd)/$(basename "$1")
cd "$(dirname "$0")/.."
LK2ND="${LK2ND:-lk2nd-mp02.img}"
mkdir -p logs; L=logs/system_flash.log; : > $L
stopp() { echo "ABBRUCH: $1" | tee -a $L; exit 1; }
[ -f "$IMG" ] || stopp "$IMG fehlt"
[ -f "$LK2ND" ] || stopp "lk2nd-Abbild fehlt: $LK2ND"
# Dateisystem pruefen: jeder Fehler (Rueckgabe ungleich 0) heisst nicht flashen – sonst droht eine Startschleife
e2fsck -fn "$IMG" >> $L 2>&1; rc=$?
[ $rc -eq 0 ] || stopp "e2fsck meldet Fehler (Code $rc) – Abbild nicht geflasht"
# Akku: Flashen und Neustart sind die groessten Lastspitzen
a=$(adb shell dumpsys battery 2>/dev/null | awk '/level/{print $2; exit}' | tr -d '\r')
[ "${a:-0}" -ge "${MIN_AKKU:-50}" ] || stopp "Akku ${a:-?} % (mindestens ${MIN_AKKU:-50} %)"
adb reboot bootloader >> $L 2>&1
ok=; for i in $(seq 1 30); do fastboot devices | grep -q fastboot && { ok=1; break; }; sleep 1; done
[ -n "$ok" ] || stopp "Bootloader nicht erreicht"
fastboot boot "$LK2ND" >> $L 2>&1
sleep 6
ok=; for i in $(seq 1 30); do fastboot getvar product 2>&1 | grep -q lk2nd && { ok=1; break; }; sleep 1; done
[ -n "$ok" ] || { fastboot reboot >> $L 2>&1; stopp "lk2nd meldet sich nicht – nichts geflasht, Telefon neu gestartet"; }
fastboot flash system "$IMG" >> $L 2>&1 && echo FLASH_OK >> $L || echo FLASH_FAIL >> $L
fastboot reboot >> $L 2>&1
echo FERTIG >> $L
grep -q FLASH_OK $L
