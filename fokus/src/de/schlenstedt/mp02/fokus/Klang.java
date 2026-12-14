package de.schlenstedt.mp02.fokus;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Klangraeume: Umgebungsklaenge in Endlosschleife aus /sdcard/Klangraeume (*.ogg, *.mp3, *.m4a) – eigene Feldaufnahmen
 * einfach dort ablegen. Sparsam: ein MediaPlayer mit setLooping, wach gehalten nur durch dessen eigenen Wachhalter,
 * solange er spielt. Der Schlaf-Timer (15/30/45/60 min) haengt am Systemwecker, nicht an einem Takt; am Ende wird
 * ueber 10 s ausgeblendet. Dienst im Vordergrund nur, solange ein Klang laeuft.
 */
public class Klang extends Service {
    static final String ORDNER = "Klangraeume";
    static final int[] TIMER = {0, 15, 30, 45, 60};
    static final long AUSBLENDEN = 10000;
    static volatile String laeuft; // Pfad des laufenden Klangs, null = still
    static volatile long ende;     // Zeitpunkt des Timers (ms), 0 = ohne Timer

    private MediaPlayer mp;
    private final Handler h = new Handler();
    private AudioManager am;
    private AudioFocusRequest afr;
    private float laut = 1f;

    static File ordner() { return new File(Environment.getExternalStorageDirectory(), ORDNER); }

    static List<File> liste() {
        List<File> l = new ArrayList<>();
        File[] f = ordner().listFiles();
        if (f == null) return l;
        Arrays.sort(f);
        for (File x : f) {
            String n = x.getName().toLowerCase(java.util.Locale.ROOT);
            if (x.isFile() && (n.endsWith(".ogg") || n.endsWith(".mp3") || n.endsWith(".m4a"))) l.add(x);
        }
        return l;
    }

    static String name(File f) {
        String n = f.getName();
        int p = n.lastIndexOf('.');
        return (p > 0 ? n.substring(0, p) : n).replace('_', ' ');
    }

    /** Klang starten (min = Timer in Minuten, 0 = ohne). */
    static void start(Context c, String pfad, int min) {
        c.startForegroundService(new Intent(c, Klang.class).setAction("start").putExtra("pfad", pfad).putExtra("min", min));
    }

    static void timer(Context c, int min) {
        if (laeuft == null) return;
        c.startForegroundService(new Intent(c, Klang.class).setAction("timer").putExtra("min", min));
    }

    static void stop(Context c) {
        if (laeuft == null) return;
        c.startForegroundService(new Intent(c, Klang.class).setAction("stop"));
    }

    static PendingIntent wecker(Context c) {
        return PendingIntent.getForegroundService(c, 2, new Intent(c, Klang.class).setAction("stop"), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        afr = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(ch -> { if (ch == AudioManager.AUDIOFOCUS_LOSS || ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) beenden(); })
            .build();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        // Mit startForegroundService gerufen: immer zuerst in den Vordergrund, sonst beendet Android die App
        startForeground(3, notiz(i != null && "start".equals(i.getAction()) ? i.getStringExtra("pfad") : laeuft));
        String a = i == null ? "stop" : i.getAction();
        if ("start".equals(a)) spielen(i.getStringExtra("pfad"), i.getIntExtra("min", 0));
        else if ("timer".equals(a)) stellen(i.getIntExtra("min", 0));
        else ausblenden();
        return START_NOT_STICKY;
    }

    private void spielen(String pfad, int min) {
        freigeben();
        if (pfad == null || am.requestAudioFocus(afr) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { beenden(); return; }
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK); // nur solange er spielt
            mp.setDataSource(pfad);
            mp.setLooping(true);
            mp.setOnErrorListener((m, w, e) -> { beenden(); return true; });
            mp.prepare();
            laut = 1f;
            mp.setVolume(laut, laut);
            mp.start();
            laeuft = pfad;
            getSharedPreferences("einst", MODE_PRIVATE).edit().putString("klangLetzter", pfad).apply();
            stellen(min);
            sendBroadcast(new Intent("de.schlenstedt.mp02.fokus.TICK").setPackage(getPackageName()));
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(3, notiz(pfad));
        } catch (Exception e) { beenden(); }
    }

    private void stellen(int min) {
        AlarmManager al = (AlarmManager) getSystemService(ALARM_SERVICE);
        al.cancel(wecker(this));
        ende = min > 0 ? System.currentTimeMillis() + min * 60000L : 0;
        if (ende > 0) al.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ende - AUSBLENDEN, wecker(this));
    }

    /** Ueber 10 s leiser werden, dann aus. Der Wachhalter des Players haelt die CPU so lange wach. */
    private void ausblenden() {
        if (mp == null) { beenden(); return; }
        h.removeCallbacksAndMessages(null);
        final float schritt = 1f / (AUSBLENDEN / 250f);
        h.post(new Runnable() {
            @Override public void run() {
                laut -= schritt;
                if (laut <= 0 || mp == null) { beenden(); return; }
                try { mp.setVolume(laut, laut); } catch (Exception ignored) { }
                h.postDelayed(this, 250);
            }
        });
    }

    private void freigeben() {
        h.removeCallbacksAndMessages(null);
        if (mp != null) { try { mp.release(); } catch (Exception ignored) { } mp = null; }
    }

    private void beenden() {
        freigeben();
        laeuft = null;
        ende = 0;
        ((AlarmManager) getSystemService(ALARM_SERVICE)).cancel(wecker(this));
        am.abandonAudioFocusRequest(afr);
        sendBroadcast(new Intent("de.schlenstedt.mp02.fokus.TICK").setPackage(getPackageName()));
        stopForeground(true);
        stopSelf();
    }

    private Notification notiz(String pfad) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("klang", getString(R.string.soundscapes), NotificationManager.IMPORTANCE_LOW));
        PendingIntent auf = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("klangraeume", true), PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, "klang").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(pfad == null ? getString(R.string.soundscapes) : name(new File(pfad))).setContentText(getString(R.string.soundscape_playing))
            .setContentIntent(auf).setOngoing(true).build();
    }

    @Override public void onDestroy() { freigeben(); laeuft = null; ende = 0; super.onDestroy(); }

    @Override public IBinder onBind(Intent i) { return null; }
}
