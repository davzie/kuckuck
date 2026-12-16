# Mitmachen · Contributing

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

Noch nicht übersetzt: Abfahrten und Karte (werden gerade zusammengelegt).

*English summary:* copy `res/values/strings.xml` to `res/values-xx/strings.xml` in every app, translate the texts
(keep keys, placeholders and array lengths), then run `python3 tools/check_strings.py` until it prints `OK`.

## Neuer Text im Code · New text in code

Nie Text fest in Java schreiben: Schlüssel in `values/` **und** `values-de/` anlegen und mit
`getString(R.string.x)` (bzw. `getResources().getQuantityString`, `getStringArray`) holen. Maschinenformate
(Dateinamen, URLs, Zahlen in Dateien) mit `Locale.ROOT`, Anzeige mit `Locale.getDefault()`.
