# kuckuck – eigene Software für das Punkt MP02 (1. Generation)

*English: [README.md](README.md)*

Ziel: die Gestaltung von Punkt behalten (Aufbau, Töne, Taube), Punkts fehlerhafte Apps durch eigene, sparsame ersetzen und neue ergänzen („kuckuck“, früher „MP02 Rebirth“).
Leitregel: so wenig Akkuverbrauch wie möglich – nichts läuft im Hintergrund, was nicht muss.

**Neu in 2.1.1 (andere Telefone):** Statusbalken mit WLAN, Empfangspunkten und Akku in den zwei Grautönen der Gestaltung;
Ruhebildschirm wie bei Punkt (Zahl im Kreis für verpasste Anrufe und Nachrichten, Glocke vor dem nächsten Wecker), wahlweise mit
Wetter oder Weltuhr (Einstellungen › Anzeige › Ruhebildschirm); keine angeschnittenen Zeilen oben und unten; Beispieltelefone unten.

<img src="site/bilder/andere/de_720x1280_ruhe.png" width="180"> <img src="site/bilder/andere/de_720x1280_menue.png" width="180"> <img src="site/bilder/andere/de_480x640_ruhe.png" width="240">

**Neu in 2.1:** Der Chat stellt Nachrichten über eine offene Leitung sofort zu und schläft dazwischen (Einstellungen ›
Töne › Chat; „alle 15 min“ spart am meisten Akku; bei eigener Gateway `MP02GW_WAIT_MAX=600` setzen). Rauschfilter für
Sprachnachrichten und Diktat (Einstellungen › Töne › Rauschfilter). Kontakte überall: Namen statt Nummern im Chat, die
Anruftaste ruft an, Geburtstage im Kalender, die Adresse eines Kontakts als Ziel in der Karte. Andere Telefone: schlichter
Statusbalken oben (Uhrzeit, Akku), ruhigerer Ruhebildschirm (nächster Wecker, Wetter), Rechner-Befehle im Zeilenraster.

## Apps
Die eine Liste aller Apps ist `apps.txt` (Ordner, Paketname, Bau, Umfang); alle Skripte lesen sie.
Stand: alle Apps bauen; am Gerät gelaufen sind bisher nur die älteren (siehe `VOR_ORT.md`, Abschnitt „Ungetestet am Gerät“).

| Ordner | App | Zweck |
|---|---|---|
| `start/` | Startbildschirm | Uhr, Menü, Statusmenü, Benachrichtigungen wie bei Punkt – ohne Dauer-Sensor; eigene Apps vor Punkts Apps |
| `telefon/` | Telefon | Standard-Telefon-App: Wählfeld, Anrufliste, Gespräch (hoch/runter = Lautstärke) |
| `kontakte/` | Kontakte | T9-Suche, Favoriten, Kurzwahl 2–9 (gilt auch am Startbildschirm und im Wählfeld) |
| `nachrichten/` | Nachrichten | Standard-SMS-App: Sprechblasen, Entwürfe, Vorlagen; MMS werden nur gemeldet |
| `wecker/` | Wecker | Wecker (Anschwellen, Vorwecken, Schlummern), Timer, Stoppuhr, Schlafenszeit, „Guten Morgen“ |
| `notizen/` | Notizen | einfache .txt-Dateien in `/sdcard/Notizen` |
| `rechner/` | Rechner | Taschenrechner nur mit Tasten (für andere Telefone, ersetzt dort Punkts eigenen) |
| `kalender/` | Kalender | iCloud per CalDAV, Erinnerungen; im Termin `#` = Verbindung dorthin, `5` = Ort auf der Karte |
| `karte/` | Karten | Dunkle Karte, Suche nach Orten und Haltestellen, Fußwege, Verbindungen mit Bus und Bahn auf der Karte (Transitous, Echtzeit), Abfahrtstafeln; GPS nur, solange sie offen ist |
| `wetter/` | Wetter | Jetzt, 24 Stunden, 7 Tage; `0` = Wetter hier |
| `hoeren/` | Hören | Hörbücher (Ordner „Hörbücher“) und Podcasts (`Podcasts/feeds.txt`); Wiedergabe über den Audiochip; neue Folgen nur im WLAN beim Laden |
| `fokus/` | Fokus | Atmen, Meditation, Pomodoro, Klangräume (`/sdcard/Klangraeume`, Schlaf-Timer) – Wartezeit über den Systemwecker |
| `diktat/` | Diktat | Sprachnotizen als .m4a in „Sprachnotizen“ |
| `karten/` | Anki | Karteikarten über AnkiDroid im Hintergrund |
| `tickets/` | Tickets | Wallet-Tickets offline zeigen (braucht libs/zxing-core.jar, liegt nicht im Repo) |
| `codes/` | Codes | Zwei-Faktor-Codes, ohne Internet |
| `listen/` | Listen | Einkauf, Erledigen – Abgleich über den eigenen Server (nicht im Release-Paket) |
| `frage/` | Claude | Fragen an Claude über den eigenen Server (nicht im Release-Paket) |
| `helfer/` | Helfer | Licht, Ruhe, Lautlos, Farben, Tastenhilfe, Anleitung; Tasten nur beim Klingeln und im Gespräch; **Ersteinrichtung** (eigener Menüeintrag) |
| `common/` | – | gemeinsame Oberfläche (`Punkt`), Eingabe, Netz, Ortung, `Apps` (eigene App zuerst) |
| `overlay/` | Übersetzungen | Deutsche Texte für die Punkt-Apps als feste Overlays im Vendor-Abbild |

## Beispieltelefone
Getestet nur auf dem Punkt MP02. Die anderen sollten laufen (Android 8 oder neuer, Tastatur), sind aber **ungetestet**; Angaben aus den verlinkten Datenblättern.

| Bildschirm | Telefon | Android | Quelle |
|---|---|---|---|
| 320×240 | Punkt MP02 | 8.1 | getestet |
| 480×640 | Dumber Mini (2,8″) | Android-basiert („Dumber OS“) | [techeblog](https://www.techeblog.com/dumber-mini-phone-specs-price-release/) |
| 480×640 | Qin F21 Pro (2,8″) | 11 | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Qin+F21+Pro+review) |
| 480×640 | Cat S22 Flip (2,8″) | 11 (Go) | [GSMArena](https://m.gsmarena.com/cat_s22_flip-11141.php) |
| 640×960 | Qin F22 Pro (3,54″) | – | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Xiaomi+Qin+F22+Pro+review) |

## Wie die Apps zusammenarbeiten
- **Telefon ↔ Kontakte ↔ Nachrichten:** „Nachricht senden“, „Nummer speichern“, „Kontakt anzeigen“, „Anrufen“ gehen immer zuerst an die eigene App (`common/…/Apps.java`), sonst an Punkts.
- **Kurzwahl:** Kontakte schreibt `Settings.Global mp02_kurz2…9`; Startbildschirm und Wählfeld lesen sie.
- **Gemeinsame Dateien unter `/sdcard/MP02/`:** `wetter.txt` (schreibt Wetter beim Laden), `heute.txt` (schreibt Kalender beim Abgleich) – beide liest „Guten Morgen“ im Wecker; `ort.txt` (letzte Position, schreiben und lesen Karten und Wetter); `zuhause.txt` (Heimatadresse: Karten speichert sie aus dem Menü eines Treffers und führt mit 0 nach Hause).
- **Schlafenszeit (Wecker):** Nicht stören setzt der Wecker selbst; Funk aus und Bildschirm dunkel/warm erledigt der Helfer (Empfänger `Schlafenszeit`, nur für Apps mit derselben Signatur); „Einschlafen mit …“ startet Fokus (Klangraum) oder Hören (Hörbuch) mit Schlaf-Timer.
- **Ersteinrichtung (Helfer):** Der Startbildschirm öffnet sie einmal von selbst, solange `/sdcard/MP02/eingerichtet.txt` fehlt. Jeder Schritt öffnet die vorhandene Stelle: Datum/Uhrzeit und WLAN (Android-Einstellungen), Karten mit Extra `zuhause` (Suche offen, 0 speichert), Wetter, Kalender mit Extra `einrichten` (Anmeldung), DAVx5, Kontakte mit Extra `seite=kurzwahl`, Wecker, AnkiDroid-Anmeldung; zuletzt Tastenhilfe und Farben. Fehlende Apps entfallen; Zurück = später.
- **Kalender → Karten:** Ort des Termins als Ziel einer Verbindung (Ankunft vor Beginn) bzw. als Suche.

## Bauen und Aufspielen
Ohne Gradle: `bash <app>/build.sh` (aapt2 → javac → d8 → zipalign → apksigner).
Benötigt lokal `sdk/` (android-27, build-tools 34) und `sdk/lambdastub/out`.

| Skript | Zweck |
|---|---|
| `einrichten.sh` | alle Apps aus `apps.txt` aufspielen, Rechte, Einstellungen (`STANDARD=1`: auch Standard-Apps setzen und Punkts Apps ausblenden) |
| `installieren.sh`, `langsam.sh` | nur neu aufspielen (schnell bzw. mit 90 s Pause je App) |
| `pruefen.sh` | alle Apps bauen, Compiler-Warnungen und SpotBugs → `pruefung.txt` |
| `release/bauen.sh` | Paket für andere: `release/dist/mp02-rebirth-<version>.zip` |
| `release/installer.sh` | geführter Einrichtungsassistent im Paket |
| `release/deinstallieren.sh` | alles entfernen, Punkts Apps wieder einschalten |
| `release/gemeinsam.sh` | App-Liste lesen, Rechte, Einstellungen – von allen Skripten eingebunden |

## Systemänderungen
**Entsperren ist Pflicht, auch für die Apps.** Punkts Firmware (`ro.build.type=user`) verweigert `adb install` mit
`INSTALL_FAILED_NOT_SUPPORT` – eine Sperre in `PackageManagerShellCommand.isAllowed()` (`services.jar`). Die frühere
Aussage „Stufe 1 braucht kein Entsperren“ war falsch. Den ganzen Weg (Bootloader entsperren, lk2nd 23.1 fürs MP02 über
`scripts/patch_lk2nd_dtb.py`, Sperre in `services.jar` aufheben) hat remowashere dokumentiert (MIT):
https://github.com/remowashere/punkt-mp02-gen1-unlock – unser `lk2nd.img` ist damit Byte für Byte identisch
(SHA-256 `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`). Installer und Assistent probieren
die Sperre mit der kleinsten App und halten sonst mit Verweis auf die Anleitung an.
**Experimentell seit 2.0.3:** Der Assistent kann das Entsperren selbst erledigen (`release/entsperren.sh`, Skripte aus dem Fork
[moschle/punkt-mp02-gen1-unlock](https://github.com/moschle/punkt-mp02-gen1-unlock) von remowasheres Arbeit). Es sind dieselben
Schritte, die am echten MP02 geklappt haben; neu ist nur, dass der Assistent sie selbst ausführt – bitte berichten, wie es lief.
Löscht alle Daten, und für das MP02 ist keine Fastboot-Tastenkombination bekannt.

- `services.jar`: Installationssperre aufgehoben (1 Byte).
- Vendor-Abbild: Übersetzungs-Overlays (`overlay/vendor_build.sh`).
- System-Abbild: BlackBerry-Prüfdienst entfernt (`patch/system_nobide.sh`).
- Sicherung aller Partitionen liegt nur lokal (`backup/`).
