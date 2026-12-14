package de.schlenstedt.mp02.telefon;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.telecom.TelecomManager;

/** Fragt das System, ob diese App die Telefon-App werden soll. Alternativ: adb shell cmd telecom set-default-dialer de.schlenstedt.mp02.telefon */
public class Standard extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            startActivity(new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName()));
        } catch (Exception ignored) { }
        finish();
    }

    static boolean istStandard(Activity a) {
        TelecomManager t = (TelecomManager) a.getSystemService(TELECOM_SERVICE);
        return t != null && a.getPackageName().equals(t.getDefaultDialerPackage());
    }
}
