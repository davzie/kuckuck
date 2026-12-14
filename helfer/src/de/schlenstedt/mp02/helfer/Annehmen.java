package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.SystemClock;
import android.telecom.TelecomManager;

/**
 * Anrufe annehmen ohne Umweg:
 *  - Annehmen-Taste lang waehrend es klingelt: annehmen und gleich auf Lautsprecher (Forenwunsch); kurz wie gewohnt
 *  - Hochheben ans Ohr (wahlweise): Sensor laeuft nur, solange es klingelt (5x pro Sekunde).
 *    Angenommen wird erst, wenn das Telefon vorher NICHT in Ohrhaltung war und dann 0,8 s ruhig am Ohr liegt –
 *    so loest ein Telefon, das schon aufrecht in der Tasche steckt, nichts aus. Auf dem Tisch mit dem
 *    Bildschirm nach unten wird nicht angenommen.
 * Braucht die per USB vergebene Berechtigung ANSWER_PHONE_CALLS.
 */
final class Annehmen implements SensorEventListener {
    static final String HEBEN = "heben";
    private final Context c;
    private final SensorManager sm;
    private final Handler h = new Handler();
    private boolean running, wasAway;
    private long earSince;

    Annehmen(Context c) {
        this.c = c;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
    }

    void klingelt() {
        if (running || !Einstellungen.get(c, HEBEN)) return;
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s == null) return;
        running = true;
        wasAway = false;
        earSince = 0;
        sm.registerListener(this, s, 200000);
    }

    void aus() {
        if (!running) return;
        running = false;
        sm.unregisterListener(this);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float x = e.values[0], y = e.values[1], z = e.values[2];
        boolean ear = Math.sqrt(x * x + y * y) > 7.0 && Math.abs(z) < 4.5 && Math.abs(x) > 3.5;
        long now = SystemClock.elapsedRealtime();
        if (!ear) { wasAway = true; earSince = 0; return; }
        if (!wasAway) return;
        if (earSince == 0) earSince = now;
        else if (now - earSince > 800) { aus(); annehmen(false); }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    void annehmen(boolean laut) {
        try { ((TelecomManager) c.getSystemService(Context.TELECOM_SERVICE)).acceptRingingCall(); } catch (Exception ignored) { return; }
        if (!laut) return;
        // Lautsprecher erst, wenn das Gespraech steht
        h.postDelayed(() -> {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            am.setSpeakerphoneOn(true);
        }, 900);
    }
}
