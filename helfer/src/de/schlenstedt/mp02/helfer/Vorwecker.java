package de.schlenstedt.mp02.helfer;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Frueher: „Sanft wecken“ (Vorwecker) im Helfer. Das wohnt jetzt im Wecker selbst (Einstellungen › Vorwecken,
 * je Wecker oder fuer alle), damit es nur eine Stelle gibt. Hier bleibt nur:
 *  - nach dem Neustart die Sensorruhe anwenden,
 *  - einen noch vom alten Helfer gestellten Vorwecker abbestellen.
 */
public class Vorwecker extends BroadcastReceiver {
    /** Alten Vorwecker-Alarm (falls noch gestellt) entfernen. */
    static void plan(Context c) {
        PendingIntent alt = PendingIntent.getBroadcast(c, 7, new Intent().setComponent(new android.content.ComponentName(c, "de.schlenstedt.mp02.helfer.Vorwecker$Vorwecken")).setAction("vorwecken"), PendingIntent.FLAG_NO_CREATE);
        if (alt != null) { ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(alt); alt.cancel(); }
    }

    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) { plan(c); Sensorruhe.apply(c); }
    }
}
