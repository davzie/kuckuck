package de.schlenstedt.mp02.hoeren;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/**
 * Gezieltes Wecken des schlafenden Prozessors waehrend der Wiedergabe:
 *  ENDE   – kurz vor Dateiende, damit der Wechsel zum naechsten Kapitel sicher klappt (15 s wach)
 *  SCHLAF – Schlaf-Timer abgelaufen: anhalten
 * Der Empfaenger laeuft, solange Android den Weckvorgang festhaelt; der kurze Wachhalter deckt den Rest ab.
 */
public class Wach extends BroadcastReceiver {
    static final String ENDE = "ende", SCHLAF = "schlaf";

    static PendingIntent pi(Context c, String what) {
        return PendingIntent.getBroadcast(c, what.hashCode(), new Intent(c, Wach.class).setAction(what), PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void at(Context c, String what, long when) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi(c, what));
    }

    static void cancel(Context c, String what) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, what));
    }

    @Override public void onReceive(Context c, Intent i) {
        PowerManager.WakeLock wl = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hoeren:wach");
        wl.acquire(15000);
        PlayerService s = PlayerService.S;
        if (s == null) return;
        if (SCHLAF.equals(i.getAction())) s.sleepNow();
    }
}
