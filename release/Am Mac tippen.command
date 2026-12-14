#!/bin/bash
# Text am Mac tippen und ins gerade markierte Feld auf dem Telefon schreiben (z. B. Anmeldung bei AnkiWeb).
# Doppelklick genügt. Nichts wird gespeichert oder protokolliert.
cd "$(dirname "$0")"
export PATH="$PWD/tools:/opt/homebrew/bin:$PATH"
. ./gemeinsam.sh 2>/dev/null || . ./release/gemeinsam.sh
tippe() { printf 'input text %s\n' "$(sq "$(printf '%s' "$1" | sed 's/ /%s/g')")" | adb shell sh 2>/dev/null; }
echo "Auf dem Telefon muss das erste Feld markiert sein (z. B. E-Mail-Adresse)."
read -r -p "Erstes Feld (sichtbar, z. B. E-Mail): " a
[ -n "$a" ] && tippe "$a"
read -r -s -p "Zweites Feld (unsichtbar, z. B. Passwort; leer = nur das erste): " b; echo
if [ -n "$b" ]; then adb shell input keyevent 61; sleep 1; tippe "$b"; sleep 1; adb shell input keyevent 66; fi
unset a b
echo "Gesendet. Schau aufs Telefon."
read -r -p "Enter zum Schließen" _
