package de.schlenstedt.mp02.nachrichten;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** „Mit Nachricht antworten“ beim Anruf ablehnen (RESPOND_VIA_MESSAGE): sendet ohne Oberflaeche. */
public class Antwort extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        final String text = i == null ? null : i.getStringExtra(Intent.EXTRA_TEXT);
        final String nr = i == null ? null : Sms.nummer(i.getData());
        if (text == null || text.trim().isEmpty() || nr == null) { stopSelf(id); return START_NOT_STICKY; }
        new Thread(() -> { Sms.senden(getApplicationContext(), nr, text.trim()); stopSelf(id); }).start();
        return START_NOT_STICKY;
    }
}
