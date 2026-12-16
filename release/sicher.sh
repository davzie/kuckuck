#!/bin/bash
# Schutz vor dem Flashen (Installer Schritt 4 und zurueck.sh). Einbinden nach gemeinsam.sh; braucht tx und stopp.
# Ein MP02 kommt nur ueber `adb reboot bootloader` sicher in Fastboot – eine Tastenkombination ist nicht bekannt.
# Darum wird nichts geflasht, solange nicht alles fuer den Rueckweg bereitliegt.

SICHERUNG="${SICHERUNG:-sicherung}"

_sha() { if command -v shasum >/dev/null 2>&1; then shasum -a 256 "$@"; else sha256sum "$@"; fi; }

# Eigene Sicherung: sicherung/system.img, vendor.img, boot.img und pruefsummen.txt (sha256), alles muss stimmen
sicherung_pruefen() {
  local f
  for f in system.img vendor.img boot.img pruefsummen.txt; do
    [ -s "$SICHERUNG/$f" ] || stopp "$(tx "Sicherung unvollstaendig: $SICHERUNG/$f fehlt. Ohne vollstaendige Sicherung wird nichts aufgespielt (ANLEITUNG-SYSTEM.md)." \
                                           "Backup incomplete: $SICHERUNG/$f is missing. Nothing is flashed without a complete backup (SYSTEM-GUIDE.md).")"
  done
  for f in system.img vendor.img boot.img; do
    grep -q " \*\{0,1\}$f\$" "$SICHERUNG/pruefsummen.txt" || stopp "$(tx "pruefsummen.txt nennt $f nicht." "pruefsummen.txt does not list $f.")"
  done
  tx "  Pruefe die Sicherung (dauert etwa eine Minute) …" "  Checking the backup (takes about a minute) …"
  ( cd "$SICHERUNG" && _sha -c pruefsummen.txt >/dev/null 2>&1 ) \
    || stopp "$(tx "Pruefsummen der Sicherung stimmen nicht. Nichts aufgespielt." "Backup checksums do not match. Nothing was flashed.")"
  tx "  ok: Sicherung vollstaendig und unbeschaedigt" "  ok: backup complete and intact"
}

# Akku mindestens 50 % (ein leerer Akku mitten im Flashen ist der schlimmste Fall)
akku_pruefen() {
  local l; l=$(adb shell dumpsys battery </dev/null 2>/dev/null | tr -d '\r' | awk -F': ' '/^ *level:/{print $2; exit}')
  case "$l" in ''|*[!0-9]*) stopp "$(tx "Akkustand nicht lesbar." "Cannot read the battery level.")" ;; esac
  local m=${AKKU_MIN:-50}
  [ "$l" -ge "$m" ] || stopp "$(tx "Akku bei $l %. Erst ueber $m % laden, dann erneut starten." "Battery at $l %. Charge above $m %, then start again.")"
  tx "  ok: Akku $l %" "  ok: battery $l %"
}

# OEM-Entsperrung (Entwickleroptionen). Nach einem Werksreset steht sie wieder auf aus, dann verweigert der Bootloader alles.
oem_pruefen_android() {
  case "$(adb shell getprop sys.oem_unlock_allowed </dev/null 2>/dev/null | tr -d '\r')" in
    0) stopp "$(tx "„OEM-Entsperrung“ ist aus (Einstellungen › Entwickleroptionen). Einschalten, dann erneut starten." \
                   "“OEM unlocking” is off (Settings › Developer options). Turn it on, then start again.")" ;;
  esac
}

# Im Bootloader warten (hoechstens 60 s)
fastboot_warten() {
  local i; for i in $(seq 1 60); do [ -n "$(fastboot devices 2>/dev/null)" ] && return 0; sleep 1; done
  stopp "$(tx "Bootloader nicht erreicht. Telefon startet normal weiter, nichts aufgespielt." "Bootloader not reached. The phone keeps starting normally, nothing was flashed.")"
}

# Im Bootloader: Flashen erlaubt? Dann lk2nd starten und pruefen, dass es wirklich laeuft. Sonst zurueck ins Android.
bootloader_vorbereiten() {
  fastboot flashing get_unlock_ability 2>&1 | grep -q "get_unlock_ability: 1" || {
    fastboot reboot >/dev/null 2>&1
    stopp "$(tx "Der Bootloader erlaubt kein Flashen („OEM-Entsperrung“ aus?). Telefon startet neu, nichts aufgespielt." \
                "The bootloader does not allow flashing (“OEM unlocking” off?). Restarting, nothing was flashed.")"
  }
  [ "$(_sha lk2nd.img | cut -d' ' -f1)" = 2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7 ] || {
    fastboot reboot >/dev/null 2>&1; stopp "$(tx "lk2nd.img ist nicht die gepruefte Fassung. Nichts aufgespielt." "lk2nd.img is not the checked version. Nothing was flashed.")"; }
  fastboot boot lk2nd.img >/dev/null 2>&1
  local i; for i in $(seq 1 40); do fastboot getvar product 2>&1 | grep -q lk2nd && { tx "  ok: lk2nd laeuft" "  ok: lk2nd running"; return 0; }; sleep 1; done
  fastboot reboot >/dev/null 2>&1
  stopp "$(tx "lk2nd startete nicht. Telefon startet neu, nichts aufgespielt." "lk2nd did not start. Restarting, nothing was flashed.")"
}
