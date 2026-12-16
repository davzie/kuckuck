#!/bin/bash
# Baut je Ziel-App ein Overlay-Paket mit den deutschen Texten aus de.json und signiert es.
set -euo pipefail
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export PATH=$JAVA_HOME/bin:/opt/homebrew/bin:$PATH
O=~/Projects/mp02/overlay
cd "$O"
mkdir -p tools out
# aapt2 aus dem apktool-Paket holen
if [ ! -x tools/aapt2 ]; then
  unzip -o -j -q ~/Projects/mp02/apktool.jar 'prebuilt/macosx/aapt2_64' -d tools 2>/dev/null || unzip -o -j -q ~/Projects/mp02/apktool.jar 'prebuilt/macosx/aapt2' -d tools
  mv tools/aapt2* tools/aapt2 2>/dev/null || true
  chmod +x tools/aapt2
fi
# Framework als Referenz
[ -f tools/framework-res.apk ] || adb pull /system/framework/framework-res.apk tools/framework-res.apk >/dev/null
# Signaturschluessel
[ -f tools/overlay.jks ] || keytool -genkeypair -keystore tools/overlay.jks -storepass $(cat ~/Projects/mp02/overlay/tools/keypass) -keypass $(cat ~/Projects/mp02/overlay/tools/keypass) -alias mp02 -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=MP02 Overlay" >/dev/null 2>&1

/usr/bin/python3 -I - <<'PY'
import json, os
from xml.sax.saxutils import escape
O = os.path.expanduser('~/Projects/mp02/overlay')
d = json.load(open(os.path.join(O, 'de.json')))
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
    open(os.path.join(w, 'res', 'values-de', 'strings.xml'), 'w').write('\n'.join(lines))
    import xml.etree.ElementTree as ET
    APP = {'com.android.mms':'Mms','com.android.dialer':'SimDialer','com.android.contacts':'SimcomContacts','com.android.systemui':'SystemUI','com.android.settings':'Settings','com.android.launcher3':'SimLauncher','com.android.deskclock':'DeskClock','com.android.phone':'TeleService'}[pkg]
    src = os.path.expanduser('~/Projects/mp02/review/src/%s/resources/res/values/strings.xml' % APP)
    en = {e.get('name'): e for e in ET.parse(src).getroot().findall('string')}
    out = ['<?xml version="1.0" encoding="utf-8"?>', '<resources>']
    for k in strings:
        if k in en:
            out.append('  ' + ET.tostring(en[k], encoding='unicode').strip().replace('<string ', '<string formatted="false" ', 1) if 'formatted' not in ET.tostring(en[k], encoding='unicode') else '  ' + ET.tostring(en[k], encoding='unicode').strip())
    out.append('</resources>')
    open(os.path.join(w, 'res', 'values', 'strings.xml'), 'w').write('\n'.join(out))
    open(os.path.join(w, 'NAME'), 'w').write(name)
PY

for w in work/*/; do
  pkg=$(basename "$w"); name=$(cat "$w/NAME")
  rm -rf "$w/compiled"; mkdir -p "$w/compiled"
  tools/aapt2 compile --dir "$w/res" -o "$w/compiled/"
  tools/aapt2 link -o "out/$name.unsigned.apk" -I tools/framework-res.apk --manifest "$w/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 27 "$w"/compiled/*.flat
  cp "out/$name.unsigned.apk" "out/$name.apk"
  jarsigner -keystore tools/overlay.jks -storepass $(cat ~/Projects/mp02/overlay/tools/keypass) -keypass $(cat ~/Projects/mp02/overlay/tools/keypass) -sigalg SHA256withRSA -digestalg SHA-256 "out/$name.apk" mp02 >/dev/null
  rm "out/$name.unsigned.apk"
  echo "OK $pkg -> out/$name.apk"
done
