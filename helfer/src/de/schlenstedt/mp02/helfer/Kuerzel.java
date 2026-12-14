package de.schlenstedt.mp02.helfer;

/**
 * Anleitung aller Tastenkuerzel – Punkts eingebaute (aus deren Programmcode ausgelesen) und unsere.
 * Je Bereich: {Taste, Wirkung}; Wirkung hoechstens etwa 28 Zeichen (Bildschirmbreite).
 * Dieselben Angaben stehen in ANLEITUNG.md im Projekt.
 */
final class Kuerzel {
    static final String[] BEREICH = {
        "Startbildschirm", "Telefon", "Im Gespräch", "Kontakte", "Nachrichten", "Notizen", "Überall",
        "Hören", "Abfahrten", "Karte", "Kalender",
        "Listen", "Anki", "Fokus", "Wecker", "Wetter", "Tickets und Codes", "Claude", "Diktat"
    };

    static final String[][][] TASTEN = {
        { // Startbildschirm (eigener, Aufbau wie bei Punkt)
            {"Punkt", "Menü"}, {"hoch", "Statusmenü: Netz, Akku, Ton"}, {"runter", "Benachrichtigungen"},
            {"Ziffer, * oder #", "Wählen beginnen"}, {"0 lang", "+ für Auslandsnummern"}, {"1 lang", "Mailbox anrufen"},
            {"2 bis 9 lang", "Kurzwahl (in Kontakten)"}, {"# lang", "Lautlos an/aus"}, {"Annehmen-Taste", "Anrufliste"},
            {"Statusmenü: Punkt lang", "Einstellungen dazu"}, {"Zurück", "im Gespräch: zum Anruf"}
        },
        { // Telefon: Anrufliste und Waehlfeld
            {"Punkt", "Auswahl zum Anruf"}, {"Annehmen-Taste", "sofort anrufen"}, {"Ziffer", "Wählfeld"},
            {"Wählfeld: runter", "Anrufen, Nachricht, Speichern"}, {"Wählfeld: Zurück", "löschen, lang = alles"},
            {"Wählfeld: 0 lang", "+"}, {"Wählfeld: * / # lang", "Pause (,) / Warten (;)"},
            {"Wählfeld: 2–9 lang", "Kurzwahl (leeres Feld)"}, {"Annehmen-Taste leer", "letzte Nummer holen"}
        },
        { // Im Gespraech
            {"Annehmen-Taste kurz", "Anruf annehmen"}, {"Annehmen-Taste lang", "annehmen auf Lautsprecher"},
            {"Zurück", "ablehnen bzw. auflegen"}, {"hoch / runter", "Lautstärke"},
            {"Punkt", "Auswahl, dann hoch/runter"}, {"Annehmen-Taste lang", "im Gespräch: Lautsprecher"},
            {"* lang", "stumm an/aus"}, {"Ziffer", "Tastentöne für Ansagen"},
            {"ans Ohr", "Bildschirm aus, Tasten zu"}, {"Hochheben", "annehmen (im Helfer an)"}
        },
        { // Kontakte
            {"Punkt", "Kontakt öffnen"}, {"Ziffern", "suchen (2 = abc …)"}, {"Zurück", "Suche kürzen"},
            {"Annehmen-Taste", "anrufen"}, {"#", "Nachricht schreiben"},
            {"Punkt auf Nummer", "Anrufen, Nachricht, Kurzwahl"}, {"Menü oben", "Neu, Meine Nummer, Kurzwahl"}
        },
        { // Nachrichten
            {"Punkt", "öffnen bzw. Menü zur Nachricht"}, {"#", "neue Nachricht / antworten"},
            {"0", "Konversation löschen (fragt)"}, {"Annehmen-Taste", "anrufen"},
            {"Schreiben: Punkt", "senden"}, {"Schreiben: runter", "Menü (Entwurf, Vorlage …)"},
            {"Schreiben: Zurück", "als Entwurf behalten"}, {"Vorlagen: 0", "Vorlage löschen (fragt)"}
        },
        { // Notizen
            {"Punkt", "lesen bzw. Menü"}, {"#", "neue Notiz / bearbeiten"}, {"0", "Notiz löschen (fragt)"},
            {"hoch / runter", "blättern"}, {"Schreiben: Punkt", "Menü (Speichern, Löschen)"},
            {"Schreiben: Zurück", "speichern"}, {"Dateien", "/sdcard/Notizen (.txt)"}
        },
        { // Helfer
            {"Ruhemodus", "im Helfer: Daten, WLAN, Bluetooth aus"},
            {"App „Helfer“", "Licht, Ruhe, Tastenhilfe …"},
            {"Sanft wecken", "jetzt im Wecker › Einstellungen"}
        },
        { // Hören
            {"Punkt oder 5", "Start/Pause"}, {"4 / 6", "30 s zurück / vor"}, {"1 / 3", "Kapitel zurück / vor"},
            {"7 / 9", "langsamer / schneller"}, {"8", "Schlaf-Timer, mehrmals"},
            {"Podcasts: *", "Sendungen neu laden"}, {"Podcasts: #", "Folge herunterladen"}
        },
        { // Abfahrten
            {"#", "Haltestelle suchen"}, {"0 zweimal", "Haltestelle entfernen"}, {"Tafel: *", "neu laden"},
            {"Verbindung: Punkt", "Einzelheiten"}, {"4 / 6", "früher / später"}, {"5", "Rückfahrt"},
            {"Mein Standort", "Start oder Haltestellen nah"},
            {"Nach Hause", "Ziel (Zuhause aus der Karte)"}
        },
        { // Karte
            {"Pfeile, 2/8, 4/6", "Karte verschieben"}, {"1 / 3", "kleiner / größer"}, {"5", "zu mir"},
            {"#", "Ort suchen, dann Punkt: Weg"}, {"Punkt", "Weg als Liste"}, {"0 zweimal", "Weg löschen"},
            {"Treffer: 0", "als Zuhause speichern"}, {"0 (ohne Weg)", "Fußweg nach Hause"}
        },
        { // Kalender
            {"hoch / runter", "Tag"}, {"2 / 8", "Woche"}, {"1 / 3", "Monat"}, {"0", "heute"},
            {"Punkt", "Tag öffnen"}, {"*", "abgleichen"}, {"# im Termin mit Ort", "Verbindung dorthin"},
            {"5 im Termin mit Ort", "Ort auf der Karte"}
        },
        { // Listen
            {"Punkt", "öffnen bzw. abhaken"}, {"#", "neuer Eintrag"}, {"0 zweimal", "Erledigtes entfernen"}, {"*", "neu laden"}
        },
        { // Anki
            {"Punkt", "lernen bzw. Antwort zeigen"}, {"1 bis 4", "nochmal, schwer, gut, leicht"}, {"*", "mit AnkiWeb abgleichen"}
        },
        { // Fokus
            {"Punkt", "starten, Pause, weiter"}, {"4 / 6", "Atemtempo bzw. Zeit"}, {"0 zweimal", "beenden"}, {"Zurück", "Liste, Timer läuft weiter"},
            {"Klangräume: Punkt", "Klang spielen bzw. stoppen"}, {"Klangräume: 4 / 6", "Schlaf-Timer 15–60 min"},
            {"Klangräume: 0", "ausblenden und stoppen"}, {"Eigene Klänge", "nach /sdcard/Klangraeume"}
        },
        { // Wecker
            {"#", "neuer Wecker"}, {"Punkt auf Wecker", "an/aus, bearbeiten, löschen"},
            {"Bearbeiten", "Anschwellen, Vorwecken …"}, {"Einstellungen", "Standard für alle Wecker"},
            {"Klingeln: hoch/runter", "Schlummern oder Stopp"}, {"Klingeln: 0, Zurück", "sofort aus"},
            {"Schlafenszeit", "Mo–Fr und Sa–So, Nicht stören"}, {"Guten Morgen: Punkt", "schließen"}
        },
        { // Wetter
            {"1 / 3", "Ort wechseln"}, {"0", "Wetter hier"}, {"*", "neu laden"}
        },
        { // Tickets und Codes
            {"Punkt", "Ticket groß und hell"}, {"0 zweimal", "Eintrag entfernen"}, {"Neu", "Datei in Download legen"}
        },
        { // Claude
            {"Punkt", "Frage senden"}, {"hoch / runter", "Antwort blättern"}, {"#", "neue Frage"}
        },
        { // Diktat
            {"Punkt", "aufnehmen bzw. abspielen"}, {"Punkt", "Aufnahme beenden"}, {"5", "Pause/weiter"},
            {"4 / 6", "10 s zurück / vor"}, {"0 zweimal", "Aufnahme löschen"}
        }
    };
}
