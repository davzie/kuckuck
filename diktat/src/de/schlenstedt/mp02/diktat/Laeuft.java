package de.schlenstedt.mp02.diktat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * Haelt die App waehrend einer Aufnahme im Vordergrund (Mitteilung „Aufnahme laeuft“), damit Android sie bei
 * Speichermangel nicht beendet – sonst bliebe eine unvollstaendige, nicht abspielbare Datei zurueck.
 * Rechnet selbst nichts.
 */
public class Laeuft extends Service {
    static void an(Context c) { c.startForegroundService(new Intent(c, Laeuft.class)); }
    static void aus(Context c) { c.stopService(new Intent(c, Laeuft.class)); }

    @Override public int onStartCommand(Intent i, int f, int id) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel("aufnahme") == null)
            nm.createNotificationChannel(new NotificationChannel("aufnahme", getString(R.string.recording), NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "aufnahme")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.recording_running))
            // singleTask (Manifest) plus Startflags: holt die laufende Instanz nach vorn statt eine zweite zu oeffnen
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), 0))
            .build());
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
