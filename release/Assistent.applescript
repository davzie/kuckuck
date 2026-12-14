-- MP02 Rebirth – Einrichtungsassistent für macOS (Fenster statt Terminal).
-- Inoffiziell, nicht von Punkt. Gleiche 8 Schritte wie installer.sh, dazu „Alles rückgängig machen“.
-- Übersetzen: siehe bauen.sh (osacompile). Alle adb-Aufrufe laufen über sh() mit Zeitgrenze.

property appTitel : "MP02 einrichten"
property pkgBasis : "de.schlenstedt.mp02"
property pauseSek : 120
property dlSeite : "https://developer.android.com/tools/releases/platform-tools"
property paketOrdner : ""
property adbPfad : ""
property fastbootPfad : ""
property notizen : {}

on run
	set paketOrdner to ""
	set adbPfad to ""
	set fastbootPfad to ""
	set notizen to {}
	try
		hauptablauf()
	on error meldung number nr
		if nr is not -128 then
			try
				activate
				display dialog "Das hat leider nicht geklappt." & linefeed & linefeed & "Es ist nichts kaputt. Prüfe, ob das Kabel fest sitzt und das Telefon eingeschaltet ist, und starte den Assistenten dann einfach noch einmal. Er macht dort weiter, wo er aufgehört hat." & linefeed & linefeed & "Technische Meldung (für Rückfragen):" & linefeed & meldung buttons {"Schließen"} default button 1 with title appTitel with icon stop
			end try
		end if
	end try
end run

on hauptablauf()
	set einrichten to "Telefon einrichten"
	set zurueck to "Alles rückgängig machen"
	activate
	set auswahl to choose from list {einrichten, zurueck} with title appTitel with prompt "MP02 Rebirth" & linefeed & linefeed & "Dieser Assistent spielt die neuen Apps auf dein Punkt MP02 und stellt alles ein. Dauer: etwa 45 Minuten. Das Telefon bleibt am Kabel; du musst es nur bedienen, wenn der Assistent darum bittet." & linefeed & linefeed & "Was möchtest du tun?" default items {einrichten} OK button name "Weiter" cancel button name "Abbrechen"
	if auswahl is false then error number -128
	ordnerFinden()
	if not (gibtEs(paketOrdner & "/gemeinsam.sh") and gibtEs(paketOrdner & "/apps.txt")) then error "Im Ordner fehlen Dateien (gemeinsam.sh oder apps.txt). Bitte das Paket noch einmal vollständig entpacken und den Ordner beisammen lassen."
	adbFinden()
	if (item 1 of auswahl) is zurueck then
		rueckgaengig()
	else
		einrichtung()
	end if
end hauptablauf

-- ───────── Einrichtung ─────────

on einrichtung()
	set progress total steps to 8
	set progress completed steps to 0
	set progress description to "Schritt 1 von 8: Werkzeug prüfen"
	set progress additional description to ""

	-- 2 Telefon
	schritt(1, "Schritt 2 von 8: Telefon verbinden")
	weiterDialog("Schritt 2 von 8: Telefon verbinden" & linefeed & linefeed & "Am MP02:" & linefeed & "1. Einstellungen › Info: 7-mal auf „Build-Nummer“ drücken. Damit erscheinen die Entwickleroptionen." & linefeed & "2. Einstellungen › System › Entwickleroptionen: „USB-Debugging“ einschalten." & linefeed & linefeed & "Dann das Kabel direkt in den Mac stecken (kein Verteiler)." & linefeed & linefeed & "Auf dem Telefon erscheint eine Frage: „Zulassen“ bestätigen." & linefeed & "Fragt der Mac, ob das Zubehör verbunden werden darf: „Erlauben“ wählen.")
	telefonAbwarten()

	-- 3 Akku
	schritt(2, "Schritt 3 von 8: Akku prüfen")
	akkuPruefen()

	-- 4 System (optional)
	schritt(3, "Schritt 4 von 8: System-Reparaturen (optional)")
	systemSchritt()

	-- 5 Apps
	appsAufspielen()

	-- 6 Berechtigungen
	set progress total steps to 8
	schritt(5, "Schritt 6 von 8: Berechtigungen werden erteilt …")
	berechtigungen()

	-- 7 Einstellungen
	schritt(6, "Schritt 7 von 8: Einstellungen werden gesetzt …")
	einstellungen()

	-- 8 Standard-Apps
	schritt(7, "Schritt 8 von 8: Startbildschirm, Telefon und Nachrichten")
	standardApps()

	schritt(8, "Fertig")
	shq("rm -f " & quoted form of fortschrittDatei())
	set zusatz to ""
	if (count of notizen) > 0 then set zusatz to linefeed & linefeed & "Hinweise:" & linefeed & zeilen(notizen)
	activate
	display dialog "Fertig. Dein MP02 ist eingerichtet." & zusatz & linefeed & linefeed & "Tipps:" & linefeed & "• Im Helfer die „Tastenhilfe“ einschalten, solange du die Tasten lernst." & linefeed & "• Sicherheit: Wenn alles läuft, am Telefon „USB-Debugging“ wieder ausschalten." & linefeed & "• Rückgängig: Diesen Assistenten erneut öffnen und „Alles rückgängig machen“ wählen." & linefeed & linefeed & "Du kannst das Kabel jetzt abziehen." buttons {"Schließen"} default button 1 with title appTitel with icon note
end einrichtung

on akkuPruefen()
	repeat
		set roh to shq("ta shell dumpsys battery | awk '/level/{print $2; exit}' | tr -d '\\r'")
		set stand to -1
		try
			set stand to roh as integer
		end try
		if stand >= 60 then exit repeat
		activate
		if stand < 0 then
			set antwort to button returned of (display dialog "Der Akkustand ließ sich nicht ablesen." & linefeed & linefeed & "Schau bitte selbst aufs Telefon: Es sollten mindestens 60 % sein." buttons {"Abbrechen", "Erneut prüfen", "Es sind über 60 %"} default button 2 cancel button 1 with title appTitel with icon caution)
			if antwort is "Es sind über 60 %" then exit repeat
		else
			display dialog "Der Akku steht bei " & stand & " %." & linefeed & linefeed & "Für die Einrichtung braucht er mindestens 60 %. Lass das Telefon am Kabel laden und prüfe später noch einmal. Du kannst den Assistenten auch schließen und später neu öffnen." buttons {"Abbrechen", "Erneut prüfen"} default button 2 cancel button 1 with title appTitel with icon caution
		end if
	end repeat
end akkuPruefen

on systemSchritt()
	if not (gibtEs(paketOrdner & "/system.img") and gibtEs(paketOrdner & "/lk2nd.img")) then return
	if fastbootPfad is "" then
		set end of notizen to "• System-Reparaturen übersprungen: Das Werkzeug „fastboot“ fehlt auf diesem Mac."
		return
	end if
	activate
	set antwort to button returned of (display dialog "Schritt 4 von 8: System-Reparaturen (optional, nur für Fortgeschrittene)" & linefeed & linefeed & "Im Ordner liegt ein System-Abbild (system.img). Es ersetzt das Grundsystem des Telefons. Für die neuen Apps ist das NICHT nötig." & linefeed & linefeed & "Wenn du unsicher bist: überspringen." buttons {"Abbrechen", "Mehr dazu", "Überspringen"} default button 3 cancel button 1 with title appTitel)
	if antwort is "Überspringen" then return
	activate
	set antwort to button returned of (display dialog "ACHTUNG – bitte genau lesen" & linefeed & linefeed & "Das Aufspielen des Systems kann das Telefon unbrauchbar machen, wenn etwas schiefgeht." & linefeed & linefeed & "Nur fortfahren, wenn beides zutrifft:" & linefeed & "• Der Bootloader des Telefons ist entsperrt." & linefeed & "• Du hast eine eigene Sicherung des alten Systems und weißt, wie du sie zurückspielst." & linefeed & linefeed & "Das Telefon startet dabei mehrmals neu. Kabel nicht abziehen. Einzelheiten stehen in ANLEITUNG-SYSTEM.md." buttons {"Abbrechen", "Ja, System aufspielen", "Überspringen"} default button 3 cancel button 1 with title appTitel with icon caution)
	if antwort is "Überspringen" then return
	try
		set progress additional description to "Telefon startet in den Bootloader …"
		sh("ta reboot bootloader", 90)
		delay 8
		set progress additional description to "Hilfsstarter wird geladen …"
		sh("t 120 \"$F\" boot " & quoted form of (paketOrdner & "/lk2nd.img"), 150)
		delay 12
		set progress additional description to "System wird aufgespielt – das dauert einige Minuten. Kabel nicht abziehen."
		sh("t 1500 \"$F\" flash system " & quoted form of (paketOrdner & "/system.img"), 1530)
		sh("t 60 \"$F\" reboot", 90)
	on error meldung
		activate
		display dialog "Das Aufspielen des Systems ist fehlgeschlagen." & linefeed & linefeed & "Spiele jetzt deine eigene Sicherung auf dem gleichen Weg zurück (siehe ANLEITUNG-SYSTEM.md). Der Assistent hört hier auf." & linefeed & linefeed & "Technische Meldung:" & linefeed & meldung buttons {"Schließen"} default button 1 with title appTitel with icon stop
		error number -128
	end try
	set progress additional description to "Warte auf den Neustart …"
	delay 20
	telefonAbwarten()
	set end of notizen to "• Das System wurde neu aufgespielt."
end systemSchritt

on appsAufspielen()
	-- Reihenfolge wie installer.sh: erst AnkiDroid (0_*), dann die Apps aus apps.txt; was im Paket fehlt, entfällt
	set roh to gem("cd " & quoted form of paketOrdner & " && for f in apps/0_*.apk; do [ -f \"$f\" ] && basename \"$f\"; done; for n in $(namen); do [ -f \"apps/$n.apk\" ] && echo \"$n.apk\"; done; true")
	set apks to {}
	repeat with z in paragraphs of roh
		if (contents of z) is not "" then set end of apks to (contents of z)
	end repeat
	set anzahl to count of apks
	if anzahl is 0 then error "Im Ordner „apps“ liegen keine App-Dateien (.apk). Bitte das Paket neu entpacken."

	set fertig to paragraphs of shq("cat " & quoted form of fortschrittDatei() & " 2>/dev/null || true")
	set schonDa to 0
	repeat with a in apks
		if fertig contains (contents of a) then set schonDa to schonDa + 1
	end repeat
	if schonDa > 0 then
		activate
		set antwort to button returned of (display dialog "Beim letzten Mal wurden schon " & schonDa & " von " & anzahl & " Apps aufgespielt." & linefeed & linefeed & "Dort weitermachen?" buttons {"Abbrechen", "Von vorn beginnen", "Weitermachen"} default button 3 cancel button 1 with title appTitel)
		if antwort is "Von vorn beginnen" then
			shq("rm -f " & quoted form of fortschrittDatei())
			set fertig to {}
		end if
	else
		weiterDialog("Schritt 5 von 8: Apps aufspielen" & linefeed & linefeed & "Jetzt kommen " & anzahl & " Apps einzeln aufs Telefon, jeweils mit " & pauseText() & " Pause. So wird der alte Akku geschont. Das dauert insgesamt etwa " & ((anzahl * (pauseSek + 30)) div 60) & " Minuten." & linefeed & linefeed & "Du musst nichts tun. Lass das Telefon am Kabel liegen und den Mac eingeschaltet.")
	end if

	set progress total steps to anzahl
	set progress completed steps to 0
	set progress description to "Schritt 5 von 8: Apps aufspielen"
	ruheAbwarten()

	set i to 1
	repeat while i <= anzahl
		set datei to item i of apks
		if fertig contains datei then
			set i to i + 1
		else
			set lbl to anzeigeName(datei)
			set progress completed steps to i - 1
			set progress description to lbl & " wird aufgespielt … Pause " & pauseText()
			set progress additional description to "App " & i & " von " & anzahl & " – wird übertragen"
			set vor to laufzeit()
			if vor < 0 then
				telefonAbwarten()
				ruheAbwarten()
				set vor to laufzeit()
			end if
			set ergebnis to shq("t 600 \"$A\" install -r " & quoted form of (paketOrdner & "/apps/" & datei) & " 2>&1 | tail -1")
			if ergebnis contains "Success" then
				pausieren(pauseSek, "App " & i & " von " & anzahl & " – Pause für den Akku")
				set nach to laufzeit()
				if nach < vor then
					neustartErklaeren()
				else
					shq("mkdir -p " & quoted form of fortschrittOrdner() & " && echo " & quoted form of datei & " >> " & quoted form of fortschrittDatei())
					set i to i + 1
				end if
			else
				set nach to laufzeit()
				if nach < vor then
					neustartErklaeren()
				else
					activate
					set antwort to button returned of (display dialog "Die App „" & lbl & "“ ließ sich nicht aufspielen." & linefeed & linefeed & "Meldung des Telefons:" & linefeed & ergebnis & linefeed & linefeed & "Meist hilft ein zweiter Versuch." buttons {"Abbrechen", "Überspringen", "Nochmal versuchen"} default button 3 cancel button 1 with title appTitel with icon caution)
					if antwort is "Überspringen" then
						set end of notizen to "• Nicht aufgespielt: " & lbl & " (Assistent später erneut starten)."
						set i to i + 1
					end if
				end if
			end if
		end if
	end repeat
	set progress completed steps to anzahl
end appsAufspielen

on neustartErklaeren()
	activate
	set antwort to button returned of (display dialog "Das Telefon ist neu gestartet oder die Verbindung ist abgerissen." & linefeed & linefeed & "Das ist nicht schlimm. Bei einem alten Akku passiert das manchmal unter Last. Es ist nichts verloren: Die fertigen Apps bleiben auf dem Telefon." & linefeed & linefeed & "Prüfe kurz, ob das Kabel fest sitzt. Das Telefon braucht jetzt etwa 5 Minuten Ruhe." & linefeed & linefeed & "Du kannst hier warten lassen oder den Assistenten schließen und später neu öffnen. Er macht dann an derselben Stelle weiter." buttons {"Später weitermachen", "5 Minuten warten und fortsetzen"} default button 2 with title appTitel with icon caution)
	if antwort is "Später weitermachen" then error number -128
	set progress description to "Das Telefon ruht sich aus …"
	pausieren(300, "Gleich geht es weiter")
	telefonAbwarten()
	ruheAbwarten()
end neustartErklaeren

on berechtigungen()
	gem("rechte_vergeben >/dev/null 2>&1; true")
	if shq("ta shell settings get secure accessibility_enabled | tr -d '\\r'") is not "1" then
		set end of notizen to "• Die Tastensteuerung ließ sich nicht automatisch einschalten (Assistent später erneut starten)."
	end if
end berechtigungen

on einstellungen()
	gem("einstellungen_setzen >/dev/null 2>&1; true")
end einstellungen

on standardApps()
	activate
	set antwort to button returned of (display dialog "Schritt 8 von 8: Neue Startseite" & linefeed & linefeed & "Sollen Startbildschirm, Telefon und Nachrichten von MP02 Rebirth ab jetzt die Standard-Apps sein?" & linefeed & linefeed & "Bei „Nein“ bleiben Punkts Apps der Standard; die neuen Apps sind trotzdem installiert." buttons {"Abbrechen", "Nein, so lassen", "Ja, umstellen"} default button 3 cancel button 1 with title appTitel)
	if antwort is not "Ja, umstellen" then
		set end of notizen to "• Startbildschirm, Telefon und Nachrichten wurden nicht umgestellt."
		return
	end if
	gem("standard_setzen >/dev/null 2>&1; true")
	activate
	set antwort to button returned of (display dialog "Sollen Punkts alte Apps ausgeblendet werden?" & linefeed & linefeed & "Betroffen: Startbildschirm, Telefon, SMS, Kontakte, Uhr, Notizen, Kalender – jeweils nur, wenn der neue Ersatz auf dem Telefon ist. Sie werden nicht gelöscht, nur versteckt. Mit „Alles rückgängig machen“ kommen sie zurück." buttons {"Abbrechen", "Nein, sichtbar lassen", "Ja, ausblenden"} default button 3 cancel button 1 with title appTitel)
	if antwort is "Ja, ausblenden" then
		-- blendet jede alte App nur aus, wenn unser Ersatz wirklich installiert ist
		set fehlend to gem("punkt_ausblenden 2>/dev/null | sed -n 's/.*(unser \\(.*\\) ist nicht installiert).*/\\1/p' | tr '\\n' ' '; true")
		if fehlend is not "" then set end of notizen to "• Punkts alte App bleibt sichtbar, weil der neue Ersatz fehlt: " & fehlend
	else
		set end of notizen to "• Punkts alte Apps sind weiter sichtbar."
	end if
end standardApps

-- ───────── Alles rückgängig machen ─────────

on rueckgaengig()
	activate
	display dialog "Alles rückgängig machen" & linefeed & linefeed & "Das entfernt alle Apps von MP02 Rebirth vom Telefon und stellt Punkts Ausgangszustand wieder her. Notizen, Wecker und Einstellungen der neuen Apps gehen dabei verloren." & linefeed & linefeed & "WICHTIG, vorher am Telefon: Im Helfer unter „Farben“ auf „Punkt-Grün“ stellen. Nur so kommt Punkts gesichertes Hintergrundbild zurück." & linefeed & linefeed & "Das Telefon muss per Kabel verbunden sein, „USB-Debugging“ eingeschaltet." buttons {"Abbrechen", "Farben sind umgestellt – entfernen"} default button 1 cancel button 1 with title appTitel with icon caution
	set namen to {}
	repeat with z in paragraphs of gem("for n in $(namen); do paket $n; done; true")
		if (contents of z) is not "" then set end of namen to (contents of z)
	end repeat
	if (count of namen) is 0 then error "Die App-Liste (apps.txt) ließ sich nicht lesen. Bitte das Paket neu entpacken."
	set progress total steps to (count of namen) + 2
	set progress completed steps to 0
	set progress description to "Alles rückgängig machen"
	set progress additional description to "Suche das Telefon …"
	telefonAbwarten()

	set progress additional description to "Einstellungen werden zurückgesetzt …"
	-- Erst Punkts Apps einschalten und zum Standard machen, dann unsere entfernen
	gem("punkt_einschalten >/dev/null 2>&1; true")
	set b to "cmd package set-home-activity com.android.launcher3/.Launcher; cmd telecom set-default-dialer com.android.dialer; settings put secure sms_default_application com.android.mms; settings put global mp02_farbe 0; settings put secure accessibility_display_inversion_enabled 0; settings delete secure enabled_accessibility_services; settings delete global mp02_tastenhilfe; for d in 2 3 4 5 6 7 8 9; do settings delete global mp02_kurz$d; done; settings put global animator_duration_scale 1; settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put system vibrate_when_ringing 0; settings put global low_power_trigger_level 15; settings put global low_power 0; settings put secure night_display_activated 0; settings put global zen_mode 0"
	shq("ta shell " & quoted form of b & " >/dev/null 2>&1")
	set progress completed steps to 1

	set i to 1
	repeat with n in namen
		set progress additional description to "App " & i & " von " & (count of namen) & " wird entfernt …"
		shq("ta uninstall " & quoted form of (contents of n) & " >/dev/null 2>&1")
		set progress completed steps to i + 1
		set i to i + 1
		delay 5
	end repeat
	shq("rm -f " & quoted form of fortschrittDatei())
	set progress completed steps to (count of namen) + 2
	set uebrig to shq("ta shell pm list packages " & pkgBasis & " | tr -d '\\r'")
	activate
	if uebrig contains pkgBasis then
		display dialog "Nicht alles ließ sich entfernen. Prüfe das Kabel und starte „Alles rückgängig machen“ bitte noch einmal." buttons {"Schließen"} default button 1 with title appTitel with icon caution
	else
		display dialog "Fertig. MP02 Rebirth ist entfernt, Punkts Apps sind wieder da." & linefeed & linefeed & "AnkiDroid bleibt installiert (eigene App; bei Bedarf am Telefon von Hand entfernen)." & linefeed & "Deine Dateien bleiben auf dem Telefon: Notizen, Sprachnotizen, Klangräume." & linefeed & "Sicherheit: Am Telefon „USB-Debugging“ wieder ausschalten." buttons {"Schließen"} default button 1 with title appTitel with icon note
	end if
end rueckgaengig

-- ───────── Ordner und Werkzeug finden ─────────

on ordnerFinden()
	set paketOrdner to do shell script "dirname " & quoted form of (POSIX path of (path to me))
	repeat until gibtEs(paketOrdner & "/apps")
		activate
		display dialog "Der Assistent findet den Ordner mit den Apps nicht." & linefeed & linefeed & "Das passiert, wenn macOS das Programm aus Sicherheitsgründen an einem anderen Ort startet. Zeige ihm bitte im nächsten Fenster den entpackten Ordner „mp02-rebirth“ (darin liegt der Ordner „apps“)." buttons {"Abbrechen", "Ordner zeigen"} default button 2 cancel button 1 with title appTitel
		set gewaehlt to POSIX path of (choose folder with prompt "Bitte den entpackten Ordner „mp02-rebirth“ auswählen:")
		if gewaehlt ends with "/" and gewaehlt is not "/" then set gewaehlt to text 1 thru -2 of gewaehlt
		if gewaehlt ends with "/apps" then set gewaehlt to text 1 thru -6 of gewaehlt
		set paketOrdner to gewaehlt
	end repeat
end ordnerFinden

on adbFinden()
	repeat
		set adbPfad to erstesVorhandene({paketOrdner & "/tools/adb", paketOrdner & "/platform-tools/adb", "/opt/homebrew/bin/adb", "/usr/local/bin/adb", (POSIX path of (path to home folder)) & "Library/Android/sdk/platform-tools/adb"})
		if adbPfad is not "" then exit repeat
		activate
		set antwort to button returned of (display dialog "Schritt 1 von 8: Werkzeug fehlt" & linefeed & linefeed & "Auf diesem Mac fehlt das kleine Hilfsprogramm „adb“. Darüber spricht der Mac mit dem Telefon. Es ist kostenlos und kommt von Google (Android)." & linefeed & linefeed & "So geht es:" & linefeed & "1. „Download-Seite öffnen“ wählen." & linefeed & "2. Dort „SDK Platform-Tools für Mac herunterladen“ anklicken und den Bedingungen zustimmen." & linefeed & "3. Die geladene Datei doppelklicken. Es entsteht ein Ordner „platform-tools“." & linefeed & "4. Diesen Ordner in den Ordner „mp02-rebirth“ ziehen (neben dieses Programm)." & linefeed & "5. Hier „Erneut suchen“ wählen." buttons {"Abbrechen", "Download-Seite öffnen", "Erneut suchen"} default button 2 cancel button 1 with title appTitel)
		if antwort is "Download-Seite öffnen" then open location dlSeite
	end repeat
	set nachbar to do shell script "dirname " & quoted form of adbPfad
	set fastbootPfad to erstesVorhandene({nachbar & "/fastboot", paketOrdner & "/tools/fastboot", "/opt/homebrew/bin/fastboot", "/usr/local/bin/fastboot"})
	-- Sperrvermerk von macOS an den mitgelieferten Werkzeugen entfernen, sonst verweigert macOS den Start.
	try
		do shell script "xattr -dr com.apple.quarantine " & quoted form of (paketOrdner & "/tools") & " " & quoted form of (paketOrdner & "/platform-tools") & " >/dev/null 2>&1; true"
	end try
	shq("ta start-server >/dev/null 2>&1")
end adbFinden

on erstesVorhandene(kandidaten)
	repeat with k in kandidaten
		try
			if (do shell script "test -x " & quoted form of (contents of k) & " && echo 1 || echo 0") is "1" then return (contents of k)
		end try
	end repeat
	return ""
end erstesVorhandene

-- ───────── Telefon ─────────

on telefonAbwarten()
	repeat
		set zustand to ""
		repeat 10 times
			set progress additional description to "Suche das Telefon …"
			set zustand to shq("ta get-state 2>/dev/null | tr -d '\\r'")
			if zustand is "device" then exit repeat
			delay 2
		end repeat
		if zustand is "device" then exit repeat
		set liste to shq("ta devices 2>/dev/null")
		if liste contains "unauthorized" then
			set hinweis to "Das Telefon ist angeschlossen, hat die Verbindung aber noch nicht erlaubt." & linefeed & linefeed & "Schau auf das Telefon: Dort steht die Frage „USB-Debugging zulassen?“. Bitte „Zulassen“ bestätigen (am besten mit Haken bei „Immer von diesem Computer“)." & linefeed & linefeed & "Erscheint die Frage nicht: Kabel abziehen, neu einstecken."
		else
			set hinweis to "Der Mac sieht das Telefon noch nicht." & linefeed & linefeed & "Bitte prüfen:" & linefeed & "• Telefon ist eingeschaltet und entsperrt." & linefeed & "• Kabel steckt direkt am Mac (kein Verteiler). Manche Kabel laden nur – notfalls ein anderes probieren." & linefeed & "• Am Telefon: Einstellungen › System › Entwickleroptionen › „USB-Debugging“ ist an." & linefeed & "• Fragt der Mac „Zubehör erlauben?“: „Erlauben“ wählen." & linefeed & "• Auf dem Telefon „Zulassen“ bestätigen." & linefeed & "• Nur ein Android-Gerät gleichzeitig anschließen."
		end if
		activate
		display dialog hinweis buttons {"Abbrechen", "Erneut versuchen"} default button 2 cancel button 1 with title appTitel with icon caution
	end repeat

	set modell to shq("ta shell getprop ro.product.model | tr -d '\\r'")
	if modell does not contain "MP02" then
		activate
		display dialog "Angeschlossen ist „" & modell & "“ – das ist kein Punkt MP02." & linefeed & linefeed & "Dieser Assistent ist nur für das MP02 gedacht und hört hier auf. Es wurde nichts verändert." buttons {"Schließen"} default button 1 with title appTitel with icon stop
		error number -128
	end if

	set progress additional description to "Telefon gefunden: " & modell & ". Warte, bis es fertig gestartet ist …"
	set versuche to 0
	repeat until shq("ta shell getprop sys.boot_completed | tr -d '\\r'") is "1"
		set versuche to versuche + 1
		if versuche > 150 then error "Das Telefon ist nach 5 Minuten noch nicht fertig gestartet."
		delay 2
	end repeat
	set progress additional description to "Telefon verbunden: " & modell
end telefonAbwarten

-- Sekunden seit dem Start des Telefons; -1, wenn es nicht antwortet.
on laufzeit()
	set roh to shq("ta shell cat /proc/uptime 2>/dev/null | cut -d. -f1 | tr -d '\\r'")
	try
		return roh as integer
	end try
	return -1
end laufzeit

-- Nach einem Start braucht das Telefon 5 Minuten, bis der Akku wieder belastbar ist.
on ruheAbwarten()
	repeat
		set lz to laufzeit()
		if lz >= 300 then exit repeat
		if lz < 0 then
			telefonAbwarten()
		else
			pausieren(300 - lz, "Das Telefon kommt nach dem Start zur Ruhe")
		end if
	end repeat
end ruheAbwarten

-- ───────── Helfer ─────────

on schritt(nummer, beschreibung)
	set progress completed steps to nummer
	set progress description to beschreibung
	set progress additional description to ""
end schritt

on pausieren(dauer, wortlaut)
	set uebrig to dauer
	repeat while uebrig > 0
		set progress additional description to wortlaut & " – noch " & zeitText(uebrig)
		delay 1
		set uebrig to uebrig - 1
	end repeat
end pausieren

on zeitText(s)
	if s >= 60 then return ((s div 60) as text) & " min " & ((s mod 60) as text) & " s"
	return (s as text) & " s"
end zeitText

on pauseText()
	if pauseSek mod 60 is 0 then
		if pauseSek is 60 then return "1 Minute"
		return ((pauseSek div 60) as text) & " Minuten"
	end if
	return (pauseSek as text) & " Sekunden"
end pauseText

on anzeigeName(datei)
	if datei contains "ankidroid" then return "AnkiDroid"
	try
		return do shell script "echo " & quoted form of datei & " | sed -e 's/\\.apk$//' -e 's/^[0-9]*_//' | awk '{print toupper(substr($0,1,1)) substr($0,2)}'"
	end try
	return datei
end anzeigeName

on weiterDialog(wortlaut)
	activate
	display dialog wortlaut buttons {"Abbrechen", "Weiter"} default button 2 cancel button 1 with title appTitel
end weiterDialog

on zeilen(liste)
	set ausgabe to ""
	repeat with z in liste
		if ausgabe is not "" then set ausgabe to ausgabe & linefeed
		set ausgabe to ausgabe & (contents of z)
	end repeat
	return ausgabe
end zeilen

on gibtEs(pfad)
	try
		return (do shell script "test -e " & quoted form of pfad & " && echo 1 || echo 0") is "1"
	end try
	return false
end gibtEs

on fortschrittOrdner()
	return (POSIX path of (path to home folder)) & "Library/Application Support/MP02 Rebirth"
end fortschrittOrdner

on fortschrittDatei()
	return fortschrittOrdner() & "/fertig.txt"
end fortschrittDatei

-- Vorspann für jeden Shell-Aufruf:
--   $A = adb, $F = fastboot
--   t SEK BEFEHL …  führt BEFEHL aus und bricht ihn nach SEK Sekunden ab (macOS hat kein „timeout“)
--   ta …            adb mit 60 Sekunden Zeitgrenze
on vorspann()
	return "A=" & quoted form of adbPfad & "; F=" & quoted form of fastbootPfad & "; t() { s=$1; shift; \"$@\" & p=$!; ( sleep $s; kill $p ) >/dev/null 2>&1 & w=$!; wait $p; r=$?; kill $w >/dev/null 2>&1; return $r; }; ta() { t 60 \"$A\" \"$@\"; }; "
end vorspann

-- Ruft Funktionen aus gemeinsam.sh auf (dieselbe Logik wie installer.sh). „adb“ ist dort unser adb mit Zeitgrenze.
on gem(aufruf)
	set innen to vorspann() & "adb() { ta \"$@\"; }; . " & quoted form of (paketOrdner & "/gemeinsam.sh") & " && { " & aufruf & "; }"
	return shq("LISTE=" & quoted form of (paketOrdner & "/apps.txt") & " /bin/bash -c " & quoted form of innen)
end gem

-- Shell-Aufruf mit Fehler bei Misserfolg. grenze = Sekunden, nach denen AppleScript selbst aufgibt.
on sh(befehl, grenze)
	with timeout of grenze seconds
		return do shell script vorspann() & befehl
	end timeout
end sh

-- Shell-Aufruf, der nie einen Fehler wirft: bei Misserfolg kommt "" zurück.
on shq(befehl)
	try
		return sh(befehl, 900)
	end try
	return ""
end shq
