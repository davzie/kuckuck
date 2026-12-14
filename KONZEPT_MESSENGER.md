# Konzept: Nachrichten als Sammelstelle (SMS, iMessage, WhatsApp, Telegram, Signal)

Stand 14.12.2026 · nur Konzept, nichts gebaut.

## Ziel
Eine Liste für alle Unterhaltungen in der Nachrichten-App, im Punkt-Stil. Jede Unterhaltung trägt klein ihren Dienst (SMS · iM · WA · TG · SI). Antworten geht auf demselben Weg zurück. Akku bleibt das oberste Gebot.

## Aufbau
- **Telefon:** Nachrichten-App spricht zwei Wege: SMS direkt über das Telefon, alles andere über **eine** Verbindung zum eigenen Server.
- **Server (eigener):** Matrix-Server (z. B. Conduit/Synapse, klein) mit Brücken:
  - Telegram: mautrix-telegram (offiziell erlaubte Fremd-Clients)
  - Signal: mautrix-signal / signal-cli als verknüpftes Gerät
  - WhatsApp: mautrix-whatsapp als verknüpftes Gerät (inoffiziell, Sperrrisiko)
- **iMessage:** nur mit einem Mac, der dauernd läuft und angemeldet ist (BlueBubbles-Server + Brücke). MacBook reicht nur, solange es offen ist.
- **App ↔ Server:** Matrix-Client-API, eine ruhende Langzeitabfrage (long-poll ~5 min) nur bei eingeschaltetem Bildschirm oder alle 15 min per JobScheduler; in der Schlafenszeit aus. Alternative: ntfy/UnifiedPush für sparsame Benachrichtigung.

## Darstellung
- Gemeinsame Liste, neueste oben; Kennzeichen des Dienstes klein vor dem Namen.
- Thread wie SMS: Sprechblasen, von oben lesen, Antwortzeile eine Taste entfernt.
- Kontakte zusammenführen: gleiche Person über Nummer/Name verknüpfen.
- Bilder: als „Bild“ mit Größe; Öffnen auf Wunsch (Datenverbrauch).

## Haken
- **Verschlüsselung:** Nachrichten werden auf dem eigenen Server entschlüsselt; Ende-zu-Ende gilt nur bis dorthin. Server absichern (Updates, Festplattenverschlüsselung, nur HTTPS, starke Zugangsdaten).
- **WhatsApp:** verstößt gegen deren Regeln, Konto kann gesperrt werden.
- **Akku:** ohne Google-Push nur ruhende Verbindung möglich; messen.
- **Aufwand:** groß (Server einrichten, Brücken anmelden, App-Teil).

## Offene Entscheidungen
1. Brücken auf dem eigenen Server? Mac für iMessage vorhanden oder iMessage weglassen?
2. WhatsApp trotz Sperrrisiko?
3. Benachrichtigung: long-poll oder ntfy?

## Reihenfolge, wenn es losgeht
1. Matrix + Telegram-Brücke auf dem Server, App-Anbindung, Akku messen.
2. Signal.
3. WhatsApp (falls gewünscht).
4. iMessage (falls Mac vorhanden).
