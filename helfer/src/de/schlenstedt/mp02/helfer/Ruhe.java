package de.schlenstedt.mp02.helfer;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.telephony.TelephonyManager;

/**
 * Ruhemodus („Zen“): Daten, WLAN und Bluetooth aus, Android-Stromsparen an – Anrufe und SMS kommen weiter durch.
 * Wahlweise klingeln nur Favoriten (Stern im Telefonbuch) und wer innerhalb von 15 Minuten zweimal anruft;
 * alle anderen Anrufe kommen still an und stehen danach in der Anrufliste.
 * Beim Ausschalten wird der vorherige Zustand wiederhergestellt.
 * Mobile Daten schalten darf nur eine System-App; als normale App bleibt dieser Teil wirkungslos (wird abgefangen).
 */
final class Ruhe {
    static SharedPreferences st(Context c) { return c.getSharedPreferences("ruhe", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return st(c).getBoolean("an", false); }

    static void toggle(Context c) {
        if (on(c)) aus(c); else an(c);
    }

    static void an(Context c) { an(c, true); }

    /** filtern = false: Nicht-stoeren nicht anfassen (die Schlafenszeit des Weckers setzt es selbst). */
    static void an(Context c, boolean filtern) {
        WifiManager wifi = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        boolean data = false;
        try { data = tm.isDataEnabled(); } catch (Exception ignored) { }
        st(c).edit().putBoolean("an", true)
            .putBoolean("wifi", wifi.isWifiEnabled())
            .putBoolean("bt", bt != null && bt.isEnabled())
            .putBoolean("data", data).apply();
        try { wifi.setWifiEnabled(false); } catch (Exception ignored) { }
        try { if (bt != null) bt.disable(); } catch (Exception ignored) { }
        try { tm.setDataEnabled(false); } catch (Exception ignored) { } // nur als System-App wirksam
        sparen(c, true);
        if (filtern) filter(c, true);
        buzz(c, new long[]{0, 60, 90, 60, 90, 60});
    }

    static void aus(Context c) {
        SharedPreferences s = st(c);
        WifiManager wifi = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        TelephonyManager tm = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        // Funk nacheinander einschalten statt gleichzeitig: drei Funkteile auf einmal sind eine Stromspitze fuer den alten Akku
        final boolean w = s.getBoolean("wifi", true), b = s.getBoolean("bt", false), d = s.getBoolean("data", true);
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        if (d) h.postDelayed(() -> { try { tm.setDataEnabled(true); } catch (Exception ignored) { } }, 0);
        if (w) h.postDelayed(() -> { try { wifi.setWifiEnabled(true); } catch (Exception ignored) { } }, 4000);
        if (b && bt != null) h.postDelayed(() -> { try { bt.enable(); } catch (Exception ignored) { } }, 8000);
        sparen(c, false);
        filter(c, false);
        s.edit().putBoolean("an", false).apply();
        buzz(c, new long[]{0, 250});
    }

    /** Android-Stromsparmodus; braucht die per USB vergebene Berechtigung WRITE_SECURE_SETTINGS. */
    static void sparen(Context c, boolean an) {
        try { Settings.Global.putInt(c.getContentResolver(), "low_power", an ? 1 : 0); } catch (Exception ignored) { }
    }

    /** Nicht-stoeren mit Ausnahmen; braucht den per USB erlaubten Zugriff auf „Nicht stoeren“. */
    static void filter(Context c, boolean an) {
        android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!nm.isNotificationPolicyAccessGranted()) return;
        SharedPreferences s = st(c);
        try {
            if (an && Einstellungen.get(c, Einstellungen.RUHE_FAV)) {
                if (!s.contains("zen_vorher")) s.edit().putInt("zen_vorher", nm.getCurrentInterruptionFilter()).apply();
                int cat = android.app.NotificationManager.Policy.PRIORITY_CATEGORY_CALLS
                        | android.app.NotificationManager.Policy.PRIORITY_CATEGORY_MESSAGES
                        | android.app.NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS; // Wecker gehen unter Android 8 im Vorrang-Modus immer durch
                int star = android.app.NotificationManager.Policy.PRIORITY_SENDERS_STARRED;
                nm.setNotificationPolicy(new android.app.NotificationManager.Policy(cat, star, star));
                nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            } else if (s.contains("zen_vorher")) {
                nm.setInterruptionFilter(s.getInt("zen_vorher", android.app.NotificationManager.INTERRUPTION_FILTER_ALL));
                s.edit().remove("zen_vorher").apply();
            }
        } catch (Exception ignored) { }
    }

    static void buzz(Context c, long[] w) {
        ((Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(VibrationEffect.createWaveform(w, -1));
    }
}
