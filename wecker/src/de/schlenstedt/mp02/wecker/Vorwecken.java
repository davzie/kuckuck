package de.schlenstedt.mp02.wecker;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Vorwecken (wie Mudita „Pre-wake-up“, frueher „Sanft wecken“ im Helfer): N Minuten vor dem Wecker ein leiser Gong,
 * auf halbem Weg ein zweiter, etwas lauterer. Dazwischen schlaeft das Telefon – kein Dienst, kein langer Wachhalter;
 * waehrend der wenigen Sekunden Gong haelt nur der MediaPlayer selbst die CPU wach.
 * Im Lautlos-/Vibrieren-Modus nur ein ganz kurzes Brummen.
 */
public class Vorwecken extends BroadcastReceiver {
    static final String GONG = "/system/media/audio/alarms/Morgenstund.ogg";
    static final float[] LAUT = {0.10f, 0.22f};

    static PendingIntent pi(Context c, long wecker, int stufe) {
        Intent i = new Intent(c, Vorwecken.class).setAction("vorwecken").putExtra("wecker", wecker).putExtra("stufe", stufe);
        return PendingIntent.getBroadcast(c, 3, i, PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Vor dem naechsten Wecker (wecker = Weckzeit, 0 = keiner) min Minuten vorher den ersten Gong stellen. */
    static void planen(Context c, long wecker, int min) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(pi(c, 0, 0));
        if (wecker <= 0 || min <= 0) return;
        long at = wecker - min * 60000L;
        long jetzt = System.currentTimeMillis();
        if (at <= jetzt) {
            // schon im Vorlauf (z. B. Wecker gerade gestellt): nur noch den zweiten Gong, falls er noch kommt
            long halb = wecker - min * 30000L;
            if (halb > jetzt + 10000) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, halb, pi(c, wecker, 1));
            return;
        }
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, wecker, 0));
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!"vorwecken".equals(i.getAction())) return;
        long wecker = i.getLongExtra("wecker", 0);
        int stufe = i.getIntExtra("stufe", 0);
        if (wecker < System.currentTimeMillis()) return;
        if (stufe == 0) { // zweiten Gong auf halbem Weg
            long halb = System.currentTimeMillis() + (wecker - System.currentTimeMillis()) / 2;
            ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, halb, pi(c, wecker, 1));
        }
        gong(c, LAUT[Math.min(stufe, LAUT.length - 1)], goAsync());
    }

    /** Einmal leise spielen; r (aus goAsync) wird nach dem Ende freigegeben, damit Android den Prozess so lange laesst. */
    static void gong(Context c, float laut, final PendingResult r) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            ((Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(VibrationEffect.createWaveform(new long[]{0, 40, 200, 40}, -1));
            if (r != null) r.finish();
            return;
        }
        final Handler h = new Handler(Looper.getMainLooper());
        final MediaPlayer[] mp = {null};
        final Runnable fertig = new Runnable() {
            boolean einmal;
            @Override public void run() {
                if (einmal) return;
                einmal = true;
                if (mp[0] != null) { try { mp[0].release(); } catch (Exception ignored) { } mp[0] = null; }
                if (r != null) r.finish();
            }
        };
        try {
            mp[0] = new MediaPlayer();
            mp[0].setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            mp[0].setWakeMode(c, PowerManager.PARTIAL_WAKE_LOCK); // nur solange der Gong klingt
            if (new java.io.File(GONG).exists()) mp[0].setDataSource(GONG);   // Punkts Ton (MP02)
            else mp[0].setDataSource(c, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM));   // andere Telefone
            mp[0].setVolume(laut, laut);
            mp[0].setOnCompletionListener(m -> h.post(fertig));
            mp[0].prepare();
            mp[0].start();
            h.postDelayed(fertig, 7000); // Morgenstund ist lang: 7 s genuegen als Gong (Empfaenger duerfen hoechstens 10 s brauchen)
        } catch (Exception e) { fertig.run(); }
    }
}
