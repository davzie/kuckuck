# Entsperren und System-Reparaturen (fortgeschritten)

*English: [SYSTEM-GUIDE.md](SYSTEM-GUIDE.md)*

Diese Reparaturen ändern Punkts System selbst. Wir verteilen keine Punkt-Software; die Skripte bauen die
Änderungen in **die Abbilder deines eigenen Telefons**. Voraussetzung: entsperrter Bootloader, lk2nd,
eine Sicherung von `system.img` und `vendor.img` deines Geräts.

## Voraussetzung für alles: Telefon entsperren

Auch die Apps (Stufe 1) brauchen ein entsperrtes Telefon. Punkts Firmware ist ein `user`-Build
(`ro.build.type=user`) und verweigert `adb install` mit `INSTALL_FAILED_NOT_SUPPORT`: Die Sperre sitzt in
`PackageManagerShellCommand.isAllowed()` in `services.jar`. Der Assistent probiert das gleich zu Beginn mit einer
kleinen App aus und hält mit einem Hinweis auf diese Anleitung an, wenn die Sperre noch aktiv ist.

Den ganzen Weg hat **remowashere** herausgefunden und aufgeschrieben (MIT-Lizenz) – vielen Dank:
**https://github.com/remowashere/punkt-mp02-gen1-unlock**

1. Bootloader entsperren.
2. lk2nd für das MP02: lk2nd 23.1, angepasst mit dem Skript `scripts/patch_lk2nd_dtb.py` aus remowasheres Anleitung.
   Unser `lk2nd.img` ist Byte für Byte identisch mit dem Ergebnis dieses Skripts. Prüfen:
   `shasum -a 256 lk2nd.img` (Mac) bzw. `sha256sum lk2nd.img` (Linux) muss ergeben:
   `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`
3. Die Installationssperre in `services.jar` aufheben, wie in der Anleitung beschrieben.

**Eingebaut (experimentell):** `entsperren.sh` (der Assistent bietet es an, wenn die Sperre aktiv ist; auf Englisch: `./unlock.sh`)
geht genau diese Schritte mit Prüfung nach jedem Schritt: OEM-Entsperrung prüfen → **beide** Schlösser des Bootloaders öffnen,
`fastboot flashing unlock` und `fastboot flashing unlock_critical` (jedes löscht alle Daten) → Vollsicherung
per lk2nd (`sicherung/`: boot, recovery, system, vendor + Prüfsummen) → Sperre in der **Kopie** deines system patchen
(remowasheres Skripte aus dem Fork `moschle/punkt-mp02-gen1-unlock`, Ordner `unlock/`) → aufspielen → Probe-Installation.
Am Rechner nötig: e2fsprogs (`brew install e2fsprogs`), python3; `vdexExtractor` liegt für Macs mit Apple-Chip bei.
Getestet mit Attrappen und der Sicherung eines echten MP02 (Ergebnis Byte für Byte gleich dem am Gerät gelaufenen
Patch); neu ist nur der automatische Ablauf, bitte berichten. Vor dem Aufspielen prüft es zusätzlich: Firmware passt zur
Sicherung, nur services.jar geändert (1 Byte Code), Akku ≥ 70 %, lk2nd-Prüfsumme. Fällt beim Aufspielen von system Strom
oder Kabel aus oder startet Android nicht, gibt es beim MP02 keine bekannte Fastboot-Taste – nur den Notfallmodus über die Platine.

Danach den Assistenten starten. Die folgenden Reparaturen (Stufe 2) sind weiterhin freiwillig.

### Gelernt an einem zweiten MP02 (22.12.2026, Firmware EU.02.01.0091)

remowasheres Anleitung geht davon aus, dass `fastboot boot` nach dem Entsperren geht. An diesem Telefon ging es nicht.
Was passierte und was die Skripte jetzt tun:

| Anzeichen | Ursache | Abhilfe |
|---|---|---|
| Telefon lädt, der Mac sieht gar kein Gerät (`system_profiler SPUSBDataType` zeigt kein Telefon) | Reines Ladekabel | Datenkabel nehmen. Die Skripte weisen nach 20 s Warten darauf hin. |
| `lk2nd startete nicht`; von Hand: `fastboot boot lk2nd.img` → `FAILED (remote: 'unlock device to use this command')`, obwohl `fastboot getvar unlocked` `yes` sagt | Der Bootloader hat ein **zweites Schloss**. `fastboot oem device-info` zeigt `Device unlocked: true`, aber `Device critical unlocked: false`. `fastboot boot` braucht beide. | `fastboot flashing unlock_critical` (löscht das Telefon noch einmal). `entsperren.sh` liest beide Schlösser im Bootloader, zeigt sie an und öffnet, was zu ist. |
| `fastboot flashing unlock_critical` → `FAILED (remote: 'oem unlock is not allowed')`, `get_unlock_ability: 0` | „OEM-Entsperrung“ ist wieder aus: **jedes** Löschen (Schloss 1 oder 2) schaltet sie aus | Einstellungen › System › Entwickleroptionen › „OEM-Entsperrung“ an. Das Skript wartet, bis sie an ist. |
| `tools/vdexExtractor` fehlt | Die mitgelieferte Datei war verschwunden (Ursache unbekannt) | `entsperren.sh` bietet an, es zu bauen. Von Hand: `git clone https://github.com/anestisb/vdexExtractor && git -C vdexExtractor checkout 78f283b60ab6991fa27eeaff7d7be16409401c08 && make -C vdexExtractor/src CC=clang CFLAGS="-std=gnu99 -O2 -Wno-error -Wno-everything -c"`, dann `vdexExtractor/bin/vdexExtractor` nach `tools/`. Das eigene `make.sh` scheitert an aktuellem clang (`-Werror`, `-Warray-parameter`). |
| `adb install` hängt direkt nach dem ersten Start des gepatchten Systems ohne jede Meldung | Das Telefon ist nach dem ersten Start noch beschäftigt | Das Skript wartet, bis das Telefon 3 Minuten läuft, dann mit Zeitgrenze, bis zu dreimal. |

Reihenfolge, die lief: Schloss 1 (`unlock`) → Telefon neu einrichten, OEM-Entsperrung an → Schloss 2 (`unlock_critical`) →
neu einrichten, OEM-Entsperrung an → `fastboot boot lk2nd.img` → Sicherung → Patch → `fastboot flash system` → mit
`fastboot fetch system` zurücklesen und Byte für Byte vergleichen (gleich) → Neustart (48 s). Ob sich Schloss 2 vor Schloss 1
öffnen lässt (spart ein Löschen), ist nicht ausprobiert. Der Fenster-Assistent (`MP02 einrichten.app`) prüft jetzt vor dem
Aufspielen ebenfalls Schloss 2 und ob lk2nd wirklich läuft, und meldet dann „nichts aufgespielt“ statt „Aufspielen fehlgeschlagen“.

## Stufe 2: Reparaturen

**Nur für Fortgeschrittene.** Ein Fehler kann eine Neustartschleife auslösen. Beim MP02 ist **keine
Tastenkombination für Fastboot bekannt**: Der Bootloader fragt beim Einschalten nur Ein/Aus und den Leiser-Eingang
des Stromchips ab, nicht das Tastenfeld. Startet Android nicht mehr, kommt man ohne Werkstatt kaum zurück.

Darum flasht der Assistent nur, wenn alles für den Rückweg bereitliegt:
- Ordner `sicherung/` neben dem Assistenten mit `system.img`, `vendor.img`, `boot.img` vom unveränderten Telefon
  und `pruefsummen.txt` (gleich nach dem Sichern anlegen: `shasum -a 256 system.img vendor.img boot.img > pruefsummen.txt`)
- Akku mindestens 50 %, Telefon am Kabel
- „OEM-Entsperrung“ an (Entwickleroptionen; nach einem Werksreset steht sie wieder auf aus)

**Rückweg nur mit `zurueck.sh`.** Es spielt boot, system und vendor aus `sicherung/` zurück und löscht in derselben
Fastboot-Sitzung userdata und cache. Nur system/vendor zurückzuspielen und die Daten zu behalten, kann genau die
Neustartschleife auslösen, aus der man nicht mehr herauskommt.

| Reparatur | Wirkung | Skript |
|---|---|---|
| Touch-Modus aus | erster Tastendruck wird nicht mehr verschluckt | `overlay/system_build.sh` |
| Doze an | Tiefschlaf bei Ruhe (Punkt hatte ihn ganz abgeschaltet) | `overlay/system_build.sh` |
| Akku-Warnung 20 %, dunkelste Helligkeit | | `overlay/system_build.sh` |
| Sperrbildschirm-Uhr minütlich | statt jede Sekunde | `sys/dexwechsel.sh` (SystemUI) |
| Startbild von kuckuck: Eule und Schriftzug, der Kuckucksruf beginnt mit dem ersten Bild | liegt dem Paket bei; der Assistent setzt es vor dem Aufspielen ins `system.img`. Ton: Punkts „Koko“, aus dem eigenen Abbild gelesen (braucht ffmpeg, sonst bleibt es stumm) | `sys/startbild.sh` |
| Ruhemodus schaltet mobile Daten ab | braucht Systemrecht für den Helfer | `patch/system_apps.sh` |

Ablauf: Abbild sichern → Skript baut das geänderte Abbild → `sys/system_flash.sh <abbild>` spielt es per lk2nd auf.

## Sprache · Language

Die eigenen Apps von kuckuck folgen der Sprache des Telefons: Deutsch, wenn das Telefon auf Deutsch steht,
sonst Englisch. Dafür ist kein Eingriff ins System nötig.

Punkts eigene Apps (Einstellungen, Kamera, Musik usw.) sind dagegen nur teilweise übersetzt. Die deutschen Texte
dafür kommen als Übersetzungs-Overlay ins Vendor-Abbild (`overlay/vendor_build.sh`, Texte in `overlay/de.json`).
Dieses Overlay wirkt **nur auf Telefonen, die auf Deutsch stehen** – auf englischen Telefonen bleiben Punkts
Apps englisch, das Overlay ist dort überflüssig. Der Assistent (installer.sh) spielt es nicht auf; es gehört zu
den optionalen System-Reparaturen dieser Anleitung.

*English:* the kuckuck apps follow the phone's language (German or English) without any system change.
The German translation overlay for Punkt's own apps (`overlay/vendor_build.sh`, vendor image) only matters on
phones set to German; on English phones it is not needed. The installer does not flash it.
