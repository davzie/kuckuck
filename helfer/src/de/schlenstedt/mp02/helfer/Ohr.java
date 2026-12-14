package de.schlenstedt.mp02.helfer;

import android.graphics.PixelFormat;
import android.view.View;
import android.view.WindowManager;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * Ersatz fuer den fehlenden Annaeherungssensor (das MP02 hat keinen).
 * Nur waehrend eines Gespraechs misst der Bewegungssensor 5x pro Sekunde die Lage des Telefons:
 *  - „am Ohr“: Telefon steht aufrecht und der Bildschirm zeigt zur Seite (normal am Ohr),
 *    oder der Bildschirm zeigt nach unten (im Liegen am Ohr, oder auf den Tisch gelegt)
 *  - jede andere Lage gilt als „weg vom Ohr“ (in der Hand, schraeg oder flach zum Draufschauen).
 * 0,6 s am Ohr → Bildschirm aus, Tasten gesperrt. 0,4 s weg → Bildschirm an.
 * Druckt die Wange trotzdem eine Taste und der Bildschirm springt an, geht er sofort wieder aus.
 * Bei Lautsprecher, Kopfhoerer oder Bluetooth passiert nichts.
 * Ohne Sperren: Am Ohr legt sich ein schwarzer Vorhang ueber alles, Hintergrund- und Tastenbeleuchtung gehen
 * auf das Minimum. Nach der normalen Bildschirmzeit schaltet Android den Bildschirm dann ganz ab.
 * Beim Herunternehmen verschwindet der Vorhang und der Bildschirm ist sofort wieder da – ohne Entsperren.
 */
final class Ohr implements SensorEventListener {
    private static final long TO_EAR_MS = 600, AWAY_MS = 400;
    private final SensorManager sm;
    private final AudioManager am;
    private final PowerManager pm;
    private final Context c;
    private final WindowManager wm;
    private View vorhang;
    private boolean running, atEar, zone;
    private long zoneSince;
    private PowerManager.WakeLock awake; // Prozessor wach halten, solange der Bildschirm am Ohr aus ist, sonst kaemen keine Sensorwerte

    Ohr(Context c) {
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        this.c = c;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean atEar() { return atEar; }

    void start() {
        if (running) return;
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s == null) return;
        running = true;
        atEar = false;
        zone = false;
        zoneSince = SystemClock.elapsedRealtime();
        sm.registerListener(this, s, 200000); // 5 Hz
    }

    void stop() {
        if (!running) return;
        running = false;
        sm.unregisterListener(this);
        if (atEar) wake();
        atEar = false;
    }

    private long freeAt; private boolean free;

    /** Freisprechen? Hoechstens alle 2 s nachfragen (Geraeteliste ist ein Systemaufruf). */
    private boolean freeHands() {
        long now = SystemClock.elapsedRealtime();
        if (now - freeAt < 2000) return free;
        freeAt = now;
        return free = checkFree();
    }

    private boolean checkFree() {
        if (am.isSpeakerphoneOn() || am.isWiredHeadsetOn() || am.isBluetoothScoOn() || am.isBluetoothA2dpOn()) return true;
        // Digitale USB-C-Headsets (z. B. Apple) meldet isWiredHeadsetOn nicht zuverlaessig: Geraeteliste pruefen
        for (android.media.AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET || t == android.media.AudioDeviceInfo.TYPE_USB_DEVICE
                    || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return true;
        }
        return false;
    }

    static boolean earZone(float x, float y, float z) {
        double upright = Math.sqrt(x * x + y * y);
        // Am Ohr liegt das Telefon schraeg entlang der Wange (Mikrofon Richtung Mund): deutliche Seitenneigung x.
        // Beim Draufschauen haelt man es gerade (x nahe 0) – so wird Lesen nie mit „am Ohr“ verwechselt.
        return (upright > 7.0 && Math.abs(z) < 4.5 && Math.abs(x) > 3.5) || z < -6.0;
    }

    @Override public void onSensorChanged(SensorEvent e) {
        boolean now = earZone(e.values[0], e.values[1], e.values[2]);
        long t = SystemClock.elapsedRealtime();
        if (now != zone) { zone = now; zoneSince = t; return; }
        if (zone && !atEar && t - zoneSince >= TO_EAR_MS && !freeHands()) {
            atEar = true;
            off();
        } else if (!zone && atEar && t - zoneSince >= AWAY_MS) {
            atEar = false;
            wake();
        } else if (atEar && freeHands()) {
            // Waehrend des Gespraechs auf Lautsprecher/Kopfhoerer gewechselt
            atEar = false;
            wake();
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    /** Bildschirm aus (wird auch aufgerufen, wenn die Wange eine Taste gedrueckt hat). */
    void off() {
        if (awake == null) awake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "helfer:ohr-sensor");
        // Akku: hoechstens 3 min wach halten. Danach darf der Prozessor schlafen; beim Herunternehmen weckt dann
        // ein Tastendruck, der Sensor meldet sich sofort wieder und der Vorhang verschwindet nach 0,4 s.
        if (!awake.isHeld()) awake.acquire(3 * 60 * 1000L);
        if (vorhang != null) return;
        vorhang = new View(c);
        vorhang.setBackgroundColor(0xff000000);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_FULLSCREEN, PixelFormat.OPAQUE);
        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF; // kleinste Stufe
        lp.buttonBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF; // Tastenlicht aus
        try { wm.addView(vorhang, lp); } catch (Exception e) { vorhang = null; }
    }

    @SuppressWarnings("deprecation")
    private void wake() {
        if (awake != null && awake.isHeld()) awake.release();
        if (vorhang != null) { try { wm.removeView(vorhang); } catch (Exception ignored) { } vorhang = null; }
        try {
            PowerManager.WakeLock w = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "helfer:ohr");
            w.acquire(1000);
        } catch (Exception ignored) { }
    }
}
