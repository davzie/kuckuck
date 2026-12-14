package de.schlenstedt.mp02.nachrichten;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** WAP_PUSH_DELIVER (MMS): wird nicht geladen, nur gemeldet, damit nichts unbemerkt bleibt. */
public class MmsEmpfang extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Sms.melden(c.getApplicationContext(), -1, c.getString(R.string.mms_received), c.getString(R.string.mms_not_shown));
    }
}
