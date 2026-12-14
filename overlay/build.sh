#!/bin/bash
# Baut je Ziel-App ein Overlay-Paket mit den deutschen Texten aus de.json und signiert es.
# Braucht ein per USB verbundenes MP02 (Framework und Ziel-Apps werden vom EIGENEN Telefon gelesen,
# nichts davon liegt im Repo) sowie apktool.jar (Apache-2.0, https://apktool.org) im Repo-Ordner
# oder unter $APKTOOL.
# aapt2: aus dem Android-SDK ($ANDROID_SDK/build-tools/<version>/aapt2), sonst aus apktool.jar (macOS).
set -euo pipefail
O="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$O/.." && pwd)"
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
. "$ROOT/common/schluessel.sh"     # KS, KP, KA (Entwicklungsschluessel wird bei Bedarf erzeugt)
APKTOOL="${APKTOOL:-$ROOT/apktool.jar}"
cd "$O"
mkdir -p work out
# aapt2: SDK bevorzugt, sonst aus dem apktool-Paket
AAPT2="${AAPT2:-}"
if [ -z "$AAPT2" ]; then AAPT2=$(ls "${ANDROID_SDK:-$ROOT/sdk}"/build-tools/*/aapt2 2>/dev/null | tail -1 || true); fi
if [ -z "$AAPT2" ]; then
  if [ ! -x work/aapt2 ]; then
    unzip -o -j -q "$APKTOOL" 'prebuilt/macosx/aapt2_64' -d work 2>/dev/null || unzip -o -j -q "$APKTOOL" 'prebuilt/macosx/aapt2' -d work
    mv work/aapt2_64 work/aapt2 2>/dev/null || true
    chmod +x work/aapt2
  fi
  AAPT2=work/aapt2
fi
export AAPT2
# Framework als Referenz (vom eigenen Telefon)
[ -f work/framework-res.apk ] || adb pull /system/framework/framework-res.apk work/framework-res.apk >/dev/null

# Englische Grundtexte der Ziel-Apps: vom eigenen Telefon holen und nur die Ressourcen entpacken (bleibt lokal in work/)
for pkg in $(/usr/bin/env python3 -I -c 'import json,sys; print(" ".join(json.load(open(sys.argv[1]))))' de.json); do
  [ -f "work/quelle/$pkg/res/values/strings.xml" ] && continue
  pfad=$(adb shell pm path "$pkg" </dev/null | tr -d '\r' | sed -n 's/^package://p' | head -1)
  [ -n "$pfad" ] || { echo "$pkg nicht auf dem Telefon gefunden" >&2; exit 1; }
  adb pull "$pfad" "work/quelle/$pkg.apk" >/dev/null
  java -jar "$APKTOOL" d -s -f -p work/apktool-framework -o "work/quelle/$pkg" "work/quelle/$pkg.apk" >/dev/null
done

/usr/bin/env python3 -I - "$O" <<'PY'
import json, os, sys
import xml.etree.ElementTree as ET
from xml.sax.saxutils import escape
O = sys.argv[1]
d = json.load(open(os.path.join(O, 'de.json'), encoding='utf-8'))
for pkg, strings in d.items():
    w = os.path.join(O, 'work', pkg)
    os.makedirs(os.path.join(w, 'res', 'values-de'), exist_ok=True); os.makedirs(os.path.join(w, 'res', 'values'), exist_ok=True)
    name = 'de.schlenstedt.mp02.overlay.' + pkg.split('.')[-1]
    open(os.path.join(w, 'AndroidManifest.xml'), 'w').write(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="%s" android:versionCode="1" android:versionName="1.0">\n'
        '  <overlay android:targetPackage="%s" android:priority="1" android:isStatic="true"/>\n'
        '  <application android:hasCode="false"/>\n'
        '</manifest>\n' % (name, pkg))
    lines = ['<?xml version="1.0" encoding="utf-8"?>', '<resources>']
    for k, v in strings.items():
        v = escape(v).replace("'", "\\'").replace('"', '\\"')
        lines.append('  <string name="%s" formatted="false">%s</string>' % (k, v))
    lines.append('</resources>')
    open(os.path.join(w, 'res', 'values-de', 'strings.xml'), 'w', encoding='utf-8').write('\n'.join(lines))
    # Standardtexte (englisch) aus der Ziel-App uebernehmen, damit jede deutsche Zeichenkette eine Vorlage hat
    src = os.path.join(O, 'work', 'quelle', pkg, 'res', 'values', 'strings.xml')
    en = {e.get('name'): e for e in ET.parse(src).getroot().findall('string')}
    out = ['<?xml version="1.0" encoding="utf-8"?>', '<resources>']
    for k in strings:
        if k in en:
            x = ET.tostring(en[k], encoding='unicode').strip()
            out.append('  ' + (x.replace('<string ', '<string formatted="false" ', 1) if 'formatted' not in x else x))
    out.append('</resources>')
    open(os.path.join(w, 'res', 'values', 'strings.xml'), 'w', encoding='utf-8').write('\n'.join(out))
    open(os.path.join(w, 'NAME'), 'w').write(name)
PY

for pkg in $(/usr/bin/env python3 -I -c 'import json,sys; print(" ".join(json.load(open(sys.argv[1]))))' de.json); do
  w="work/$pkg"; name=$(cat "$w/NAME")
  rm -rf "$w/compiled"; mkdir -p "$w/compiled"
  "$AAPT2" compile --dir "$w/res" -o "$w/compiled/"
  "$AAPT2" link -o "out/$name.unsigned.apk" -I work/framework-res.apk --manifest "$w/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 27 "$w"/compiled/*.flat
  cp "out/$name.unsigned.apk" "out/$name.apk"
  jarsigner -keystore "$KS" -storepass "$KP" -keypass "$KP" -sigalg SHA256withRSA -digestalg SHA-256 "out/$name.apk" "$KA" >/dev/null
  rm "out/$name.unsigned.apk"
  echo "OK $pkg -> out/$name.apk"
done
