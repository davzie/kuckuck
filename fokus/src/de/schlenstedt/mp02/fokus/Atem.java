package de.schlenstedt.mp02.fokus;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Atmen wie auf der Apple Watch: beim Einatmen ein feines Klopfen, beim Ausatmen Ruhe.
 * Das Muster laeuft als Endlosschleife im Vibrationsmotor-Dienst; die App selbst rechnet nichts.
 */
final class Atem {
    static final float IN = 0.4f; // Anteil Einatmen am Atemzug

    static long cycle(int perMin) { return 60000L / perMin; }

    static void start(Context c, int perMin) {
        long all = cycle(perMin), in = (long) (all * IN), out = all - in;
        int taps = (int) Math.max(1, in / 110);
        long[] w = new long[taps * 2 + 1];
        w[0] = 0;
        for (int i = 0; i < taps; i++) { w[1 + i * 2] = 14; w[2 + i * 2] = 96; }
        w[w.length - 1] += out; // Pause zum Ausatmen
        ((Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(VibrationEffect.createWaveform(w, 0));
        Ende.st(c).edit().clear().putInt("kind", 2).putInt("rate", perMin).putLong("since", System.currentTimeMillis())
            .putBoolean("on", true).putString("label", "Atmen").apply();
        // Sicherung: vergessenes Atmen endet nach 4 h (praktisch ohne Grenze) (der Vibrationsdienst haelt sonst endlos einen Wachhalter)
        ((android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(
            android.app.AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 240 * 60000L, Ende.pi(c));
    }

    static void stop(Context c) {
        ((Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE)).cancel();
    }
}
