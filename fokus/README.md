# Fokus – Klangräume

Klangräume spielt Umgebungsklänge in Endlosschleife (Regen, Wald, Meer, Feldaufnahmen …) mit Schlaf-Timer
(aus/15/30/45/60 min, am Ende 10 s Ausblenden). Die App bringt **keine** Klänge mit.

## Eigene Klänge ablegen

- Ordner: `/sdcard/Klangraeume` (per USB oder `adb push datei.ogg /sdcard/Klangraeume/`)
- Formate: `.ogg`, `.mp3`, `.m4a`. Am lückenlosesten loopt **Ogg Vorbis**; MP3 hat oft eine kleine Pause am Schleifenende.
- Der Dateiname ist der Anzeigename (`Regen_am_Fenster.ogg` → „Regen am Fenster“).
- Für den schwachen Akku: Mono, 44,1 kHz, 96–128 kbit/s reichen. 1–5 Minuten Länge genügen, die Schleife läuft endlos.

## Freie Quellen (Lizenz selbst prüfen)

- **freesound.org** – nach Lizenz „Creative Commons 0“ filtern (CC0 = ohne Bedingungen nutzbar). Andere CC-Lizenzen verlangen Namensnennung.
- **BBC Sound Effects** (sound-effects.bbcrewind.co.uk) – nur für private Nutzung (RemArc-Lizenz), nicht weitergeben.
- **Eigene Feldaufnahmen** – mit der Diktat-App oder einem Rekorder aufnehmen und als Ogg speichern.

Nichts davon wird automatisch heruntergeladen. Nur selbst gewählte Dateien liegen im Ordner; nicht ins Repo einchecken.

## Aufruf von außen

Die Schlafenszeit im Wecker („Einschlafen mit … Klangraum“) startet `MainActivity` mit den Extras
`klangraum=true` und `minuten=<Timer>`: Dann läuft der zuletzt gehörte Klangraum (sonst der erste) mit diesem Timer.

## Berechtigung

`READ_EXTERNAL_STORAGE` wird per `einrichten.sh` vergeben (`pm grant de.schlenstedt.mp02.fokus …`).
