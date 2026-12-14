package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.os.IBinder;
import java.io.FileOutputStream;

/**
 * Stoppt den Dauerbetrieb des Bewegungssensors durch Punkts Startbildschirm (50 Abfragen pro Sekunde, auch bei
 * ausgeschaltetem Bildschirm, fuer die versteckte Funktion „Umdrehen = Nicht stoeren“).
 * Der Startbildschirm selbst laesst sich nicht aendern (Systemsignatur). Stattdessen kommt Androids Sensordienst in
 * den eingebauten „eingeschraenkten Modus“: Er schaltet alle laufenden Sensoren ab und laesst danach nur noch Apps
 * zu, deren Paketname „de.schlenstedt.mp02“ enthaelt.
 * Wird pro Prozessstart nur einmal erfolgreich gesetzt (der Modus gilt bis zum Neustart des Systems; dabei startet
 * auch dieser Prozess neu). Braucht die per USB vergebene Berechtigung DUMP.
 * Rueckgaengig: Helfer-Einstellung „Sensor Startbildschirm“ oder adb shell dumpsys sensorservice enable.
 */
final class Sensorruhe {
    static final String KEY = "sensorruhe", ERLAUBT = "de.schlenstedt.mp02";
    private static Boolean gesetzt; // zuletzt erfolgreich gesetzter Zustand (true = eingeschraenkt)

    static void apply(Context c) {
        boolean soll = Einstellungen.get(c, KEY);
        if (gesetzt != null && gesetzt == soll) return; // schon erledigt: kein Systemaufruf beim Einschalten des Bildschirms
        if (send(c, soll ? new String[]{"restrict", ERLAUBT} : new String[]{"enable"})) gesetzt = soll;
    }

    private static boolean send(Context c, String[] args) {
        try {
            IBinder b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, "sensorservice");
            if (b == null) return false;
            java.io.File f = new java.io.File(c.getFilesDir(), "sensorruhe.txt");
            try (FileOutputStream out = new FileOutputStream(f)) { b.dump(out.getFD(), args); }
            String r = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            return !r.contains("Permission Denial");
        } catch (Throwable t) { return false; }
    }
}
