package de.schlenstedt.mp02.nachrichten;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.telephony.SmsManager;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

/** Gemeinsames fuer Liste, Empfang und Antwortdienst. Alles hier laeuft im Hintergrund (Datenbank). */
final class Sms {
    static final String CH = "sms";
    static final int MELDUNG = 1;
    static final ConcurrentHashMap<String, String> NAMEN = new ConcurrentHashMap<>();
    /** Gerade offener Faden im Vordergrund (dann keine Mitteilung), sonst -1. */
    static volatile long offen = -1;

    private Sms() { }

    static String name(Context c, String nr) {
        if (nr == null || nr.isEmpty()) return c.getString(R.string.unknown);
        String n = NAMEN.get(nr);
        if (n != null) return n;
        n = nr;
        try (Cursor q = c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(nr)),
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) n = q.getString(0);
        } catch (Exception ignored) { } // ohne Kontaktrecht: Nummer zeigen
        NAMEN.put(nr, n);
        return n;
    }

    /** Nummer aus sms:/smsto:/mms:-Adresse (ohne ?body=…, bei mehreren die erste). */
    static String nummer(Uri u) {
        if (u == null) return null;
        String s = u.getSchemeSpecificPart();
        if (s == null) return null;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int k = s.indexOf(',');
        if (k >= 0) s = s.substring(0, k);
        s = s.trim();
        return s.isEmpty() ? null : s;
    }

    /** In den Postausgang schreiben und senden (lange Texte in Teilen). Nicht im UI-Thread aufrufen. */
    static void senden(Context c, String an, String text) {
        long jetzt = System.currentTimeMillis();
        Uri u = null;
        try {
            ContentValues v = new ContentValues();
            v.put(Telephony.Sms.ADDRESS, an);
            v.put(Telephony.Sms.BODY, text);
            v.put(Telephony.Sms.DATE, jetzt);
            v.put(Telephony.Sms.READ, 1);
            v.put(Telephony.Sms.SEEN, 1);
            v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX);
            v.put(Telephony.Sms.THREAD_ID, Telephony.Threads.getOrCreateThreadId(c, an));
            u = c.getContentResolver().insert(Telephony.Sms.CONTENT_URI, v);
        } catch (Exception ignored) { }
        try {
            SmsManager sm = SmsManager.getDefault();
            ArrayList<String> teile = sm.divideMessage(text);
            ArrayList<PendingIntent> pis = new ArrayList<>();
            Intent i = new Intent(c, Gesendet.class).setData(u);
            for (int n = 0; n < teile.size(); n++)
                pis.add(n == teile.size() - 1 ? PendingIntent.getBroadcast(c, (int) (jetzt & 0xffffff), i, PendingIntent.FLAG_ONE_SHOT) : null);
            sm.sendMultipartTextMessage(an, null, teile, pis, null);
        } catch (Exception e) {
            typ(c, u, Telephony.Sms.MESSAGE_TYPE_FAILED);
        }
    }

    static void typ(Context c, Uri u, int typ) {
        if (u == null) return;
        ContentValues v = new ContentValues();
        v.put(Telephony.Sms.TYPE, typ);
        try { c.getContentResolver().update(u, v, null, null); } catch (Exception ignored) { }
    }

    /** Eine Mitteilung (immer dieselbe Nummer: nie zwei Toene fuer eine Nachricht). */
    static void melden(Context c, long faden, String wer, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(new NotificationChannel(CH, c.getString(R.string.channel_messages), NotificationManager.IMPORTANCE_HIGH));
        Intent i = new Intent(c, MainActivity.class).putExtra("faden", faden)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        nm.notify(MELDUNG, new Notification.Builder(c, CH)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(wer)
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setWhen(System.currentTimeMillis())
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT))
            .build());
    }

    static void leise(Context c) { c.getSystemService(NotificationManager.class).cancel(MELDUNG); }
}
