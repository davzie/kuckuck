# Stufe 2: System-Reparaturen (fortgeschritten)

Diese Reparaturen ändern Punkts System selbst. Wir verteilen keine Punkt-Software; die Skripte bauen die
Änderungen in **die Abbilder deines eigenen Telefons**. Voraussetzung: entsperrter Bootloader, lk2nd,
eine Sicherung von `system.img` und `vendor.img` deines Geräts.

**Risiko:** Ein Fehler kann einen Neustart-Kreis auslösen. Rückweg: die eigene Sicherung genauso aufspielen.
Vorher Akku über 60 %, Telefon am Kabel.

| Reparatur | Wirkung | Skript |
|---|---|---|
| Touch-Modus aus | erster Tastendruck wird nicht mehr verschluckt | `overlay/system_build.sh` |
| Doze an | Tiefschlaf bei Ruhe (Punkt hatte ihn ganz abgeschaltet) | `overlay/system_build.sh` |
| Akku-Warnung 20 %, dunkelste Helligkeit | | `overlay/system_build.sh` |
| Startbildschirm ohne Dauer-Sensor | rund 100 Sensor-Weckrufe pro Sekunde weniger | `sys/dexwechsel.sh` (Launcher) |
| Sperrbildschirm-Uhr minütlich | statt jede Sekunde | `sys/dexwechsel.sh` (SystemUI) |
| Anrufliste: Namen sauber nachschlagen | offene Datenbankabfragen geschlossen | `sys/namensuche.smali` |
| SMS: Pfeile zeilenweise | lange Nachrichten durchblättern | `sys/mms_patch.sh` |
| Neue Startanimation: die Taube fliegt frei | Ton aus der Original-Animation des eigenen Telefons | `sys/taube_bauen.sh`, dann `sys/taube.sh` |
| Ruhemodus schaltet mobile Daten ab | braucht Systemrecht für den Helfer | `patch/system_apps.sh` |

Ablauf: Abbild sichern → Skript baut das geänderte Abbild → `sys/system_flash.sh <abbild>` spielt es per lk2nd auf.

Werkzeuge (nicht im Repo): `e2fsprogs` (debugfs, e2fsck), `adb`/`fastboot`, ein lk2nd-Abbild für das MP02
(`LK2ND=<pfad>`), für die Smali-Änderungen `apktool.jar` (`APKTOOL=<pfad>`). Alle Abbilder, gezogenen APKs und
Zwischenstände bleiben lokal und dürfen nicht veröffentlicht werden (sie enthalten Punkt-Software).
