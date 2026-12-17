# kuckuck – own software for the Punkt MP02 (1st generation)

*Deutsch: [README.de.md](README.de.md)*

Goal: keep Punkt's design (layout, sounds, dove), replace Punkt's buggy apps with our own lean ones and add new
ones ("kuckuck", formerly "MP02 Rebirth"). Guiding rule: as little battery use as possible – nothing runs in the
background that doesn't have to. Also runs as a plain app package on other Android keypad phones (preview).

**Download and website:** https://moschle.github.io/mp02-rebirth/ · releases: https://github.com/moschle/mp02-rebirth/releases
The apps follow the phone's language (English, or German if the phone is set to German); the setup assistant
follows the computer's language. Key shortcuts: [GUIDE.md](GUIDE.md).

**New in 2.1.1 (other phones):** status bar with Wi-Fi, signal dots and battery in the two greys of the design; idle screen like
Punkt's (number in a circle for missed calls and messages, a bell before the next alarm), optionally with weather or world clock
(Settings › Display › Idle screen); no half-cut rows at the top or bottom; example phones below.

<img src="site/bilder/andere/en_720x1280_ruhe.png" width="180"> <img src="site/bilder/andere/en_720x1280_menue.png" width="180"> <img src="site/bilder/andere/en_480x640_ruhe.png" width="240">

**New in 2.1:** Chat delivers messages at once over an open line and sleeps in between (Settings › Sounds › Chat;
"every 15 min" saves the most battery; with your own gateway set `MP02GW_WAIT_MAX=600`). Noise filter for voice messages
and Dictation (Settings › Sounds › Noise filter). Contacts everywhere: names instead of numbers in Chat, call key calls,
birthdays in the Calendar, a contact's address as a destination in Maps. Other phones: a plain status bar on top (time,
battery), a calmer idle screen (next alarm, weather), calculator commands on the row grid; "Listen" is now "Audio".

## Apps
The single list of all apps is `apps.txt` (folder, package name, build, scope); all scripts read it.

| Folder | App | Purpose |
|---|---|---|
| `start/` | Home screen | clock, menu, status menu, notifications like Punkt's – no constant sensor; own apps before Punkt's |
| `telefon/` | Phone | default phone app: dial pad, call log, in-call screen (up/down = volume) |
| `kontakte/` | Contacts | T9 search, favourites, speed dial 2–9 (also on the home screen and in the dial pad) |
| `nachrichten/` | Messages | default SMS app: bubbles, drafts, templates; MMS are only announced |
| `wecker/` | Alarms | alarms (fade in, pre-alarm, snooze), timer, stopwatch, world clock, bedtime, "Good morning" |
| `notizen/` | Notes | plain .txt files in `/sdcard/Notizen` |
| `rechner/` | Calculator | keys-only calculator (for other phones, replaces their own) |
| `kalender/` | Calendar | iCloud via CalDAV, reminders; in an event `#` = connection there, `5` = place on the map |
| `karte/` | Maps | dark map, search for places and stops, walking routes, public transport on the map (Transitous, real time), departure boards; GPS only while open |
| `wetter/` | Weather | places list, 24 hours with rain, 10 days; `0` = weather here |
| `hoeren/` | Audio | audiobooks (folder "Hörbücher") and podcasts (`Podcasts/feeds.txt`); new episodes only on Wi-Fi while charging |
| `fokus/` | Focus | breathing, meditation, pomodoro, soundscapes (`/sdcard/Klangraeume`, sleep timer) |
| `diktat/` | Dictation | voice notes as .m4a in "Sprachnotizen" |
| `karten/` | Anki | flashcards via AnkiDroid in the background |
| `tickets/` | Tickets | show wallet tickets offline (needs libs/zxing-core.jar, not in the repo) |
| `codes/` | Codes | two-factor codes, without internet |
| `listen/` | Lists | shopping, to-dos – synced via your own server (not in the release package) |
| `frage/` | Claude | questions to Claude via your own server (not in the release package) |
| `helfer/` | Helper | light, quiet, silent, colours, key help, guide; keys only while ringing and in calls; **first-time setup** |
| `common/` | – | shared UI (`Punkt`), input, network, location, `Apps` (own app first) |
| `overlay/` | Translations | German texts for Punkt's apps as fixed overlays in the vendor image |

## Example phones
Tested only on the Punkt MP02. The others should work (Android 8 or newer, keypad), but are **untested**; figures from the linked spec pages.

| Screen | Phone | Android | Source |
|---|---|---|---|
| 320×240 | Punkt MP02 | 8.1 | tested |
| 480×640 | Dumber Mini (2.8″) | Android-based "Dumber OS" | [techeblog](https://www.techeblog.com/dumber-mini-phone-specs-price-release/) |
| 480×640 | Qin F21 Pro (2.8″) | 11 | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Qin+F21+Pro+review) |
| 480×640 | Cat S22 Flip (2.8″) | 11 (Go) | [GSMArena](https://m.gsmarena.com/cat_s22_flip-11141.php) |
| 640×960 | Qin F22 Pro (3.54″) | – | [UL Benchmarks](https://benchmarks.ul.com/hardware/phone/Xiaomi+Qin+F22+Pro+review) |

## How the apps work together
- **Phone ↔ Contacts ↔ Messages:** "Send message", "Save number", "Show contact", "Call" always go to our own app first (`common/…/Apps.java`), otherwise to Punkt's.
- **Speed dial:** Contacts writes `Settings.Global mp02_kurz2…9`; home screen and dial pad read them.
- **Shared files in `/sdcard/MP02/`:** `wetter.txt` (written by Weather), `heute.txt` (written by Calendar) – both read by "Good morning" in Alarms; `ort.txt` (last position, Maps and Weather); `zuhause.txt` (home address: Maps saves it from a result's menu and goes home with 0).
- **Bedtime (Alarms):** Alarms sets Do not disturb itself; radios off and screen dim/warm is done by the Helper (receiver `Schlafenszeit`, only for apps with the same signature); "Fall asleep with …" starts Focus (soundscape) or Listen (audiobook) with a sleep timer.
- **First-time setup (Helper):** the home screen opens it once by itself while `/sdcard/MP02/eingerichtet.txt` is missing. Each step opens the existing place; missing apps are skipped; Back = later.
- **Calendar → Maps:** the event's place as the destination of a connection (arrival before the start) or as a search.

## Build and install
No Gradle: `bash <app>/build.sh` (aapt2 → javac → d8 → zipalign → apksigner).
Needs a local `sdk/` (android-27, build-tools 34) and `sdk/lambdastub/out`.

| Script | Purpose |
|---|---|
| `einrichten.sh` | install all apps from `apps.txt`, permissions, settings (`STANDARD=1`: also set default apps and hide Punkt's apps) |
| `installieren.sh`, `langsam.sh` | reinstall only (fast, or with a 90 s pause per app) |
| `pruefen.sh` | build all apps, compiler warnings and SpotBugs → `pruefung.txt` |
| `release/bauen.sh` | package for others: `release/dist/mp02-rebirth-<version>.zip` |
| `release/installer.sh` | guided setup assistant in the package |
| `release/deinstallieren.sh` | remove everything, switch Punkt's apps back on |
| `release/zurueck.sh` | way back to Punkt's system from your own backup (restores and erases data in one go) |
| `release/gemeinsam.sh`, `release/sicher.sh` | app list, permissions, settings; safety checks before flashing |

## System changes
**Unlocking is required, even for the apps.** Punkt's firmware (`ro.build.type=user`) refuses `adb install` with
`INSTALL_FAILED_NOT_SUPPORT` – a gate in `PackageManagerShellCommand.isAllowed()` (`services.jar`). The whole way
(unlock the bootloader, lk2nd 23.1 for the MP02 via `scripts/patch_lk2nd_dtb.py`, remove the gate in
`services.jar`) was documented by remowashere (MIT): https://github.com/remowashere/punkt-mp02-gen1-unlock – our
`lk2nd.img` is byte-identical (SHA-256 `2566be7d3c6a624f8bb9c876a01676c415141852d7626614c7967920679938f7`).
Details and warnings: [release/SYSTEM-GUIDE.md](release/SYSTEM-GUIDE.md).
**Experimental since 2.0.3:** the assistant can do the unlocking itself (`release/entsperren.sh`, scripts from the fork
[moschle/punkt-mp02-gen1-unlock](https://github.com/moschle/punkt-mp02-gen1-unlock) of remowashere's work). It uses the same steps that
were done successfully on a real MP02; what's new is that the assistant runs them itself, so please report how it goes.
It erases all data, and no fastboot key combination is known for the MP02.

- `services.jar`: install gate removed (1 byte).
- Vendor image: translation overlays (`overlay/vendor_build.sh`).
- System image: BlackBerry check service removed (`patch/system_nobide.sh`).
