# Contributing

Thanks for helping! The most valuable contribution right now is **testing on a real Punkt MP02 (1st generation)**.
Bug reports and pull requests in English or German are welcome.

## Reporting a device test

Use the issue template **"Gerätetest / Device test"**. Please work through this checklist:

1. **Firmware version** – e.g. `EU.02.01.0091`. Find it with `adb shell getprop ro.build.display.id`
   (or in the phone's settings under *About*).
2. **What is installed** – release package version or commit, stage 1 only or also stage 2 (system fixes),
   whether our apps are set as defaults or run next to Punkt's apps.
3. **App and test steps** – copy the exact item(s) from [TESTING.md](TESTING.md) (app heading + wording).
4. **Result** – passed / failed / partly, what you expected and what happened.
5. **Battery** – level before and after (`adb shell dumpsys battery`), and whether the phone was on the cable.
   Unexpected reboots are important: note what was happening right before.
6. **SIM / network** – with or without SIM, carrier country, LTE/VoLTE if relevant (no numbers, please).
7. **Logs (optional)** – `adb logcat -d > log.txt` right after the problem. **Remove personal data** (phone numbers,
   names, message text, locations) before attaching.

## Reporting a bug

Use the **"Fehler / Bug"** template: app, steps to reproduce, expected vs. actual result, firmware version.

## Eine Sprache hinzufügen · Adding a language

Alle Texte der eigenen Apps stehen in Ressourcen, nicht im Java-Code:

- `<app>/res/values/strings.xml` – Englisch (Standard, gilt für jede Sprache ohne eigene Datei)
- `<app>/res/values-de/strings.xml` – Deutsch

Neue Sprache, z. B. Französisch (`fr`):

1. Für jede App in `apps.txt`: `res/values/strings.xml` nach `res/values-fr/strings.xml` kopieren.
2. Nur die Texte zwischen den Tags übersetzen; `name="…"` bleibt, ebenso Platzhalter wie `%1$s` / `%1$d`
   und Listen (`string-array`) mit gleich vielen Einträgen. Apostroph als `\'`, `&` als `&amp;`,
   Prozentzeichen in Texten mit Platzhaltern als `%%`, führende/folgende Leerzeichen als ` `.
3. Datumsmuster (`*_pattern`) sind `SimpleDateFormat`-Muster – an die Gewohnheit der Sprache anpassen.
4. Die gemeinsamen Texte `common_*` stehen in jeder App (die Klassen in `common/` haben keine eigenen
   Ressourcen und lesen sie per `Punkt.text`).
5. Prüfen: `python3 tools/check_strings.py` – meldet fehlende oder überzählige Schlüssel, falsche Platzhalter
   und unmaskierte Zeichen. Muss „OK“ ausgeben.

Die Apps wählen die Sprache des Telefons automatisch. Die Installationsskripte (`release/installer.sh`,
`release/Assistent.applescript`) kennen Deutsch und Englisch (Funktion `tx` bzw. `my tx`).

*English summary:* copy `res/values/strings.xml` to `res/values-xx/strings.xml` in every app, translate the texts
(keep keys, placeholders and array lengths), then run `python3 tools/check_strings.py` until it prints `OK`.

## Neuer Text im Code · New text in code

Nie Text fest in Java schreiben: Schlüssel in `values/` **und** `values-de/` anlegen und mit
`getString(R.string.x)` (bzw. `getResources().getQuantityString`, `getStringArray`) holen. Maschinenformate
(Dateinamen, URLs, Zahlen in Dateien) mit `Locale.ROOT`, Anzeige mit `Locale.getDefault()`.

## Pull requests

- Java 8 language level, API 27, no Gradle, no new dependencies unless unavoidable; keep battery use minimal
  (nothing running in the background that doesn't have to).
- Build with `bash <app>/build.sh`; run `bash pruefen.sh` and `python3 tools/check_strings.py` before submitting.
- **Never commit** Punkt software or anything pulled from a phone (APKs, images, decompiled code or resources,
  `bootanimation.zip`), keystores, tokens or personal data. `.gitignore` covers the usual paths; CI runs Gitleaks
  and Semgrep on every push.
- By contributing you agree that your contribution is licensed under GPL-3.0-or-later.
