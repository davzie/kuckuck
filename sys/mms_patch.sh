#!/bin/bash
# Baut Punkts SMS-App (Mms.apk vom eigenen Telefon) mit der Zeilensprung-Ergaenzung neu und liefert nur die neue classes.dex.
# Aufruf: bash sys/mms_patch.sh   ->  sys/mms_neu.dex  (danach mit dexwechsel.sh ins Systemabbild)
# Braucht apktool.jar (Apache-2.0, https://apktool.org) im Repo-Ordner oder unter $APKTOOL.
# Alle Zwischenstaende (mms.apk, mms_smali/, mms_neu.*) bleiben lokal und gehoeren nicht ins Repo.
set -e
cd "$(dirname "$0")"
J=java; [ -x /opt/homebrew/opt/openjdk@17/bin/java ] && J=/opt/homebrew/opt/openjdk@17/bin/java
APKTOOL="${APKTOOL:-../apktool.jar}"
[ -f mms.apk ] || adb pull /system/priv-app/Mms/Mms.apk mms.apk
[ -d mms_smali ] || $J -jar "$APKTOOL" d -r -f -o mms_smali mms.apk
mkdir -p mms_smali/smali/de/schlenstedt
cp MmsTaste.smali mms_smali/smali/de/schlenstedt/
F='mms_smali/smali/com/android/mms/ui/NewComposeMessage$6.smali'
if ! grep -q MmsTaste "$F"; then
  perl -0pi -e 's/(\.method public onKey\(Landroid\/view\/View;ILandroid\/view\/KeyEvent;\)Z\n    \.locals 5\n\n    \.prologue\n)/$1    invoke-static {p1, p2, p3}, Lde\/schlenstedt\/MmsTaste;->taste(Landroid\/view\/View;ILandroid\/view\/KeyEvent;)Z\n\n    move-result v0\n\n    if-eqz v0, :mp02_weiter\n\n    const\/4 v0, 0x1\n\n    return v0\n\n    :mp02_weiter\n/' "$F"
  grep -q MmsTaste "$F" || { echo "Einfuegen fehlgeschlagen"; exit 1; }
fi
$J -jar "$APKTOOL" b -o mms_neu.apk mms_smali
unzip -o -q mms_neu.apk classes.dex -d mms_neu_dex
mv mms_neu_dex/classes.dex mms_neu.dex && rmdir mms_neu_dex
echo "OK sys/mms_neu.dex"
