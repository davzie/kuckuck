package de.schlenstedt.mp02.start;

import android.app.Activity;
import android.app.AlarmManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telephony.PhoneStateListener;
import android.telephony.ServiceState;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Startbildschirm nach dem Vorbild des Punkt-Launchers (com.android.launcher3 / SimLauncher), gleich aufgebaut:
 *  Ruhe     grosse Uhr (77 px, x 5), rechts Wochentag und Datum (x 225), darunter ab y 134 bis zu drei
 *           Zeilen in 24 px: Benachrichtigungen, Netzproblem, Akku (nur wenn laedt oder knapp).
 *  Punkt    Hauptmenue (Punkt.Liste wie LvListView), hoch = Statusmenue (StatusMenu), runter = Benachrichtigungen.
 *  Tasten   Ziffern, * und # waehlen, lang 0 = "+", lang 1 = Mailbox, lang 2-9 = Kurzwahl (shortcut_N aus Punkts
 *           Einstellungen), Annehmen = Anrufliste, Zurueck im Gespraech = zurueck zum Anruf.
 * Besser als das Original: kein Beschleunigungssensor (das Original lief dauernd mit ~100 Hz fuer
 * Umdrehen-zum-Stummschalten), keine Dauer-Dienste; gezeichnet wird nur zur vollen Minute (TIME_TICK)
 * und bei echten Aenderungen, und nur bei eingeschaltetem Bildschirm. Eigene Apps vor Punkts Apps.
 */
public class Start extends Activity {
    static final int RUHE = 0, MENUE = 1, STATUS = 2, MELDUNGEN = 3;
    static final String TELEFON = "de.schlenstedt.mp02.telefon", NACHRICHTEN = "de.schlenstedt.mp02.nachrichten",
        KONTAKTE = "de.schlenstedt.mp02.kontakte", WECKER = "de.schlenstedt.mp02.wecker",
        NOTIZEN = "de.schlenstedt.mp02.notizen", HELFER = "de.schlenstedt.mp02.helfer", SETTINGS = "com.android.settings";

    /** Menue: Name und Paket(e); das erste installierte und eingeschaltete gewinnt (eigene App vor Punkts).
     *  Angezeigt wird der Name aus R.array.app_names (gleiche Reihenfolge); der deutsche Name hier ist nur Rueckfall. */
    static final String[][] APPS = {
        {"Telefon", TELEFON, "com.android.dialer"},
        {"Nachrichten", NACHRICHTEN, "com.android.mms"},
        {"Kontakte", KONTAKTE, "com.android.contacts"},
        {"Wecker", WECKER, "com.android.deskclock"},
        {"Notizen", NOTIZEN, "com.android.simnote"},
        {"Rechner", "de.schlenstedt.mp02.rechner", "com.android.calculator2"},
        {"Kalender", "de.schlenstedt.mp02.kalender", "ch.punkt.mp02.calendar"},
        {"Karten", "de.schlenstedt.mp02.karte"},
        {"Wetter", "de.schlenstedt.mp02.wetter"},
        {"Hören", "de.schlenstedt.mp02.hoeren"},
        {"Listen", "de.schlenstedt.mp02.listen"},
        {"Diktat", "de.schlenstedt.mp02.diktat"},
        {"Fokus", "de.schlenstedt.mp02.fokus"},
        {"Anki", "de.schlenstedt.mp02.karten"},
        {"Tickets", "de.schlenstedt.mp02.tickets"},
        {"Codes", "de.schlenstedt.mp02.codes"},
        {"Claude", "de.schlenstedt.mp02.frage"},
        {"Einstellungen", HELFER, SETTINGS}
    };

    int ansicht = RUHE;
    Uhr uhr; Kopf kopf; Punkt.Liste liste;
    SharedPreferences prefs;
    TelephonyManager tm;
    final Handler h = new Handler();
    int akku = -1, signal = -1, dienst = -1, menueSel;
    boolean laedt, voll, usb, aus, lang;
    int verpassteAnrufe, ungeleseneSms;
    String meldung; long meldungSeit;

    // ---------- Ereignisse (nur solange sichtbar registriert) ----------

    final BroadcastReceiver takt = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_OFF: aus = true; if (ansicht != RUHE) zeige(RUHE); return;
                case Intent.ACTION_SCREEN_ON: aus = false; zaehlen(); break;
                case Intent.ACTION_TIME_TICK: case Intent.ACTION_TIME_CHANGED: case Intent.ACTION_TIMEZONE_CHANGED:
                    neuZeichnen(); return;
                case Intent.ACTION_BATTERY_CHANGED: {
                    int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                    int p = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                    boolean v = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0) == BatteryManager.BATTERY_STATUS_FULL;
                    if (l == akku && (p != 0) == laedt && v == voll && (p == BatteryManager.BATTERY_PLUGGED_USB) == usb) return; // nur Spannung o. ae.
                    akku = l; laedt = p != 0; voll = v; usb = p == BatteryManager.BATTERY_PLUGGED_USB;
                    break;
                }
            }
            if (ansicht == STATUS) status(false); else neuZeichnen();
        }
    };

    final Runnable nachzaehlen = new Runnable() {
        @Override public void run() { zaehlen(); }
    };
    final ContentObserver beobachter = new ContentObserver(h) {
        @Override public void onChange(boolean selbst) { h.removeCallbacks(nachzaehlen); h.postDelayed(nachzaehlen, 800); }
    };
    final Runnable statusNeu = new Runnable() { @Override public void run() { if (ansicht == STATUS) status(false); } };

    final PhoneStateListener funk = new PhoneStateListener() {
        @Override public void onServiceStateChanged(ServiceState s) {
            int d = s == null ? -1 : s.getState();
            if (d == dienst) return;
            dienst = d;
            if (ansicht == STATUS) status(false); else neuZeichnen();
        }
        @Override public void onSignalStrengthsChanged(SignalStrength s) {
            int l = s == null ? -1 : s.getLevel();
            if (l == signal) return;
            signal = l;
            if (ansicht == STATUS) status(false);
        }
    };

    /** Dienststatus immer (selten), Signalstaerke nur im Statusmenue. */
    void funkHoeren(boolean an) {
        int was = !an ? PhoneStateListener.LISTEN_NONE
            : PhoneStateListener.LISTEN_SERVICE_STATE | (ansicht == STATUS ? PhoneStateListener.LISTEN_SIGNAL_STRENGTHS : 0);
        try { tm.listen(funk, was); } catch (Exception ignored) { }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        prefs = getSharedPreferences("start", MODE_PRIVATE);
        tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        uhr = new Uhr(this);
        liste = new Punkt.Liste(this);
        kopf = new Kopf(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(uhr);
        root.addView(liste);
        root.addView(kopf);
        setContentView(root);
        zeige(RUHE);
        // Ohne diese Rechte blieben Zaehler (verpasste Anrufe, neue SMS) und Kurzwahl still leer. Die Einrichtung vergibt sie;
        // falls nicht, genau einmal fragen (nicht bei jedem Start – der Startbildschirm darf nie in einer Abfrage haengen).
        if (!prefs.getBoolean("rechteGefragt", false)) {
            List<String> fehlt = new ArrayList<>();
            for (String r : new String[]{android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.READ_SMS,
                    android.Manifest.permission.READ_CONTACTS, android.Manifest.permission.CALL_PHONE, android.Manifest.permission.READ_PHONE_STATE})
                if (checkSelfPermission(r) != PackageManager.PERMISSION_GRANTED) fehlt.add(r);
            prefs.edit().putBoolean("rechteGefragt", true).apply();
            if (!fehlt.isEmpty()) try { requestPermissions(fehlt.toArray(new String[0]), 1); fragt = true; } catch (Exception ignored) { }
        }
        if (!fragt) ersteinrichtung(); // sonst nach der Abfrage (nie zwei Fenster uebereinander)
    }

    boolean fragt;

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { zaehlen(); ersteinrichtung(); }

    /**
     * Ersteinrichtung am Telefon (App Helfer): genau einmal von selbst zeigen, solange /sdcard/MP02/eingerichtet.txt fehlt.
     * Die Datei schreibt die Ersteinrichtung am Ende; spaeter jederzeit ueber den eigenen Eintrag im Menue erreichbar.
     */
    void ersteinrichtung() {
        if (prefs.getBoolean("einrichtungGezeigt", false)) return;
        prefs.edit().putBoolean("einrichtungGezeigt", true).apply();
        try {
            if (new java.io.File(new java.io.File(android.os.Environment.getExternalStorageDirectory(), "MP02"), "eingerichtet.txt").exists()) return;
        } catch (Exception ignored) { }
        try {
            startActivity(new Intent().setClassName("de.schlenstedt.mp02.helfer", "de.schlenstedt.mp02.helfer.Ersteinrichtung")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) { } // Helfer fehlt: Startbildschirm laeuft wie immer
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        for (String a : new String[]{Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BATTERY_CHANGED,
                Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_AIRPLANE_MODE_CHANGED,
                AudioManager.RINGER_MODE_CHANGED_ACTION, WifiManager.WIFI_STATE_CHANGED_ACTION,
                BluetoothAdapter.ACTION_STATE_CHANGED, "android.net.wifi.WIFI_AP_STATE_CHANGED"})
            f.addAction(a);
        registerReceiver(takt, f);
        try { getContentResolver().registerContentObserver(CallLog.Calls.CONTENT_URI, true, beobachter); } catch (Exception ignored) { }
        try { getContentResolver().registerContentObserver(Uri.parse("content://sms"), true, beobachter); } catch (Exception ignored) { }
        aus = !((PowerManager) getSystemService(POWER_SERVICE)).isInteractive();
        dienst = -1;
        funkHoeren(true);
        zaehlen();
        if (ansicht == MENUE) menue(); else if (ansicht == STATUS) status(false); else if (ansicht == MELDUNGEN) meldungen();
        uhr.invalidate();
    }

    @Override protected void onPause() {
        super.onPause();
        unregisterReceiver(takt);
        getContentResolver().unregisterContentObserver(beobachter);
        funkHoeren(false);
        h.removeCallbacksAndMessages(null);
    }

    /** Home-Taste: zurueck zur Uhr, Menue beim naechsten Mal wieder oben (wie das Original). */
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); menueSel = 0; zeige(RUHE); }

    void zeige(int a) {
        if (a != MENUE) imOrdner = false;
        ansicht = a;
        uhr.setVisibility(a == RUHE ? View.VISIBLE : View.GONE);
        Punkt.balkenOhneUhr = a == RUHE; getWindow().getDecorView().invalidate(); // Uhrzeit oben nur, wo keine grosse Uhr steht
        liste.setVisibility(a == RUHE ? View.GONE : View.VISIBLE);
        kopf.setVisibility(a == MELDUNGEN ? View.VISIBLE : View.GONE);
        liste.hint = "";
        liste.status("");
        if (a == MENUE) menue();
        else if (a == STATUS) status(true);
        else if (a == MELDUNGEN) meldungen();
        if (!isFinishing()) funkHoeren(true);
        (a == RUHE ? uhr : liste).requestFocus();
    }

    void neuZeichnen() {
        if (aus) return;
        if (ansicht == RUHE) uhr.invalidate(); else if (ansicht == MELDUNGEN) kopf.invalidate();
    }

    /** Kurze Rueckmeldung (wie die Toasts des Originals), im Ruhebildschirm als oberste Zeile. */
    void hinweis(String s) {
        if (ansicht == RUHE) {
            meldung = s; meldungSeit = SystemClock.uptimeMillis();
            uhr.invalidate();
            h.postDelayed(new Runnable() { @Override public void run() { uhr.invalidate(); } }, 3100);
        } else liste.status(s); // immer sichtbar, auch ohne Tastenhilfe
    }

    // ---------- Hauptmenue ----------

    String paket(String[] app) {
        PackageManager pm = getPackageManager();
        for (int i = 1; i < app.length; i++) {
            try { if (pm.getApplicationInfo(app[i], 0).enabled && pm.getLaunchIntentForPackage(app[i]) != null) return app[i]; }
            catch (PackageManager.NameNotFoundException ignored) { }
        }
        return null;
    }

    /** Nur die feste Liste; fremde Launcher-Apps (Punkts Musik, Galerie …) erscheinen nicht. */
    void menue() {
        PackageManager pm = getPackageManager();
        List<Punkt.Item> it = new ArrayList<>();
        Set<String> bekannt = new HashSet<>();
        bekannt.add(getPackageName());
        String[] namen = getResources().getStringArray(R.array.app_names);
        for (int j = 0; j < APPS.length; j++) {
            String[] a = APPS[j];
            for (int i = 1; i < a.length; i++) bekannt.add(a[i]); // ersetzte Punkt-Apps nicht doppelt zeigen
            String p = paket(a);
            if (p == null) continue;
            if (Punkt.MP02 && j < 3) continue;   // MP02: Telefon, Nachrichten, Kontakte liegen auf Anruftaste und F1/F3 (wie Punkt)
            it.add(new Punkt.Item(j < namen.length ? namen[j] : a[0], null, pm.getLaunchIntentForPackage(p)));
        }
        // Andere Telefone: auch fremde Apps (Hersteller, selbst installiert) im Ordner; # waehlt „Im Menue zeigen“.
        // Das MP02 bleibt bei der festen Liste.
        Set<String> imMenue = getSharedPreferences("menue", MODE_PRIVATE).getStringSet("zeigen", new HashSet<String>());
        if (!Punkt.MP02) {
            Set<String> schon = new HashSet<>();
            for (Punkt.Item x : it) schon.add(pkt(x));
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(q, 0)) {
                String p = r.activityInfo.packageName;
                if (bekannt.contains(p) || schon.contains(p) || p.startsWith("de.schlenstedt.mp02")) continue;
                Intent l = pm.getLaunchIntentForPackage(p);
                if (l == null) continue;
                schon.add(p);
                it.add(new Punkt.Item(r.loadLabel(pm).toString(), imMenue.contains(p) ? getString(R.string.in_menu) : null, l));
            }
        }
        // Wie Punkt: oben Punkts eigene Eintraege in Punkts Reihenfolge, alle weiteren Apps im Ordner „Anwendungen“ (wie beim MP02A)
        final List<String> vorn = new ArrayList<>();
        for (int j = 0; j < 3; j++) { String p = paket(APPS[j]); if (p != null) vorn.add(p); }   // Telefon, Nachrichten, Kontakte (nicht auf dem MP02)
        for (String q : new String[]{"de.schlenstedt.mp02.kalender", "ch.punkt.mp02.calendar", WECKER, "com.android.deskclock", NOTIZEN, "com.android.simnote",
                "de.schlenstedt.mp02.rechner", "com.android.calculator2", HELFER, SETTINGS}) vorn.add(q);
        List<Punkt.Item> oben = new ArrayList<>(), rest = new ArrayList<>();
        List<Punkt.Item> gewaehlt = new ArrayList<>();
        for (Punkt.Item x : it) (vorn.indexOf(pkt(x)) >= 0 ? oben : imMenue.contains(pkt(x)) && !imOrdner ? gewaehlt : rest).add(x);
        if (imOrdner) for (Punkt.Item x : it) if (imMenue.contains(pkt(x)) && vorn.indexOf(pkt(x)) < 0) rest.add(x);
        java.util.Collections.sort(oben, (x, y) -> vorn.indexOf(pkt(x)) - vorn.indexOf(pkt(y)));
        java.util.Collections.sort(rest, (x, y) -> x.text.compareToIgnoreCase(y.text));
        java.util.Collections.sort(gewaehlt, (x, y) -> x.text.compareToIgnoreCase(y.text));
        if (!imOrdner) for (Punkt.Item x : gewaehlt) oben.add(new Punkt.Item(x.text, null, x.tag));
        if (imOrdner) { liste.set(rest, ordnerSel); return; }
        if (!rest.isEmpty()) oben.add(new Punkt.Item(getString(R.string.applications), null, "ordner"));
        liste.set(oben, menueSel);
    }

    boolean imOrdner;
    int ordnerSel;
    static String pkt(Punkt.Item x) {
        return x.tag instanceof Intent && ((Intent) x.tag).getComponent() != null ? ((Intent) x.tag).getComponent().getPackageName() : "";
    }

    // ---------- Statusmenue (StatusMenu des Originals) ----------

    /** Reihenfolge wie im Original: [USB] [Tethering] Netzwerk, Batterie, Lautlos, Flugzeugmodus, Bluetooth; neu: Wi-Fi, Helfer. */
    void status(boolean anfang) {
        final String AN = getString(R.string.turn_on), AUS = getString(R.string.turn_off);
        List<Punkt.Item> it = new ArrayList<>();
        String neu = Neu.version(this);
        if (neu != null) it.add(new Punkt.Item(getString(R.string.new_version, neu), getString(R.string.new_version_how), "neu"));
        Neu.pruefe(this);
        if (usb) it.add(new Punkt.Item(getString(R.string.usb_connection), getString(usbSync() ? R.string.sync_mode : R.string.charge_only), "usb"));
        if (tetheringErlaubt()) {
            boolean t = hotspot();
            it.add(new Punkt.Item(getString(t ? R.string.tethering_on : R.string.tethering_off), t ? AUS : AN, "tether"));
        }
        it.add(new Punkt.Item(getString(R.string.network_percent, flugmodus() ? 0 : Math.max(0, signal) * 25), netzTipp(), "netz"));
        int a = akku >= 0 ? akku : ((BatteryManager) getSystemService(BATTERY_SERVICE)).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        it.add(new Punkt.Item(getString(R.string.battery_is, a), getString(voll ? R.string.full : laedt ? R.string.charging : R.string.not_charging), "akku"));
        boolean still = ((AudioManager) getSystemService(AUDIO_SERVICE)).getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
        it.add(new Punkt.Item(getString(still ? R.string.silent_on : R.string.silent_off), still ? AUS : AN, "lautlos"));
        boolean flug = flugmodus();
        it.add(new Punkt.Item(getString(flug ? R.string.airplane_on : R.string.airplane_off), flug ? AUS : AN, "flug"));
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        if (bt != null) {
            boolean b = bt.isEnabled();
            it.add(new Punkt.Item(getString(b ? R.string.bluetooth_on : R.string.bluetooth_off), b ? AUS : AN, "bt"));
        }
        WifiManager wm = wifi();
        if (wm != null) {
            boolean w = wm.isWifiEnabled();
            it.add(new Punkt.Item(getString(w ? R.string.wifi_on : R.string.wifi_off), w ? AUS : AN, "wlan"));
        }
        if (start(HELFER) != null) it.add(new Punkt.Item(getString(R.string.helper), null, "helfer"));
        Punkt.Item jetzt = liste.current();
        Object vorher = anfang || jetzt == null ? "akku" : jetzt.tag; // Original: Fokus startet auf der Batterie
        int sel = 0;
        for (int i = 0; i < it.size(); i++) if (it.get(i).tag.equals(vorher)) sel = i;
        liste.set(it, sel);
    }

    void schalte(String k) {
        String m = null;
        try {
            switch (k) {
                case "lautlos": m = lautlos(); break;
                case "flug": flugUmschalten(); break;
                case "bt": {
                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                    if (bt == null) break;
                    boolean an = bt.isEnabled();
                    if (an ? bt.disable() : bt.enable()) m = getString(an ? R.string.bluetooth_off : R.string.bluetooth_on);
                    else einstellung(k);
                    break;
                }
                case "wlan": {
                    WifiManager wm = wifi();
                    boolean an = wm.isWifiEnabled();
                    if (wm.setWifiEnabled(!an)) m = getString(an ? R.string.wifi_off : R.string.wifi_on);
                    else einstellung(k);
                    break;
                }
                case "tether": {
                    boolean an = hotspot();
                    if (hotspotSetzen(!an)) m = getString(an ? R.string.tethering_off : R.string.tethering_on);
                    else einstellung(k); // braucht Systemrechte: dann Punkts Tethering-Einstellungen
                    break;
                }
                case "akku": return;
                default: einstellung(k); return; // netz, usb, helfer
            }
        } catch (Exception e) { einstellung(k); return; }
        if (ansicht == RUHE) { if (m != null) hinweis(m); }
        else { status(false); h.postDelayed(statusNeu, 700); } // WLAN/Bluetooth brauchen einen Moment
    }

    /** Lange Punkt-Taste im Statusmenue (Original: Bluetooth, Tethering) bzw. Rueckfall, wenn Schalten nicht erlaubt ist. */
    boolean einstellung(String k) {
        switch (k) {
            case "netz": return oeffne(komp("com.android.phone", "com.android.phone.MobileNetworkSettings"), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            case "akku": return oeffne(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY));
            case "lautlos": return oeffne(new Intent(Settings.ACTION_SOUND_SETTINGS));
            case "flug": return oeffne(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            case "bt": return oeffne(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            case "wlan": return oeffne(new Intent(Settings.ACTION_WIFI_SETTINGS));
            case "tether": return oeffne(komp(SETTINGS, "com.android.settings.Settings$TetheringSettingsActivity"),
                komp(SETTINGS, "com.android.settings.TetherSettings"), new Intent(Settings.ACTION_WIRELESS_SETTINGS));
            case "usb": return oeffne(komp(SETTINGS, "com.android.settings.OptionUsbDiffActivity").putExtra("other", usbSync() ? "Sync mode" : "Charging"));
            case "helfer": return oeffne(start(HELFER));
        }
        return false;
    }

    /** Wie das Original: an -> aus; aus -> vibrieren oder still je nach "Beim Klingeln vibrieren". */
    String lautlos() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            return getString(R.string.silent_off);
        }
        boolean vib = Settings.System.getInt(getContentResolver(), "vibrate_when_ringing", 0) == 1;
        try { am.setRingerMode(vib ? AudioManager.RINGER_MODE_VIBRATE : AudioManager.RINGER_MODE_SILENT); }
        catch (SecurityException e) { am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); } // ohne Bitte-nicht-stoeren-Zugriff
        return getString(R.string.silent_on);
    }

    boolean flugmodus() { return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1; }

    /** Versteckte Schnittstelle (nur mit Systemrechten); sonst die Einstellungsseite. */
    void flugUmschalten() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            ConnectivityManager.class.getMethod("setAirplaneMode", boolean.class).invoke(cm, !flugmodus());
        } catch (Throwable t) { einstellung("flug"); }
    }

    WifiManager wifi() { return (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE); }

    boolean hotspot() {
        try { return (Boolean) WifiManager.class.getMethod("isWifiApEnabled").invoke(wifi()); }
        catch (Throwable t) { return false; }
    }

    boolean hotspotSetzen(boolean an) {
        try {
            Object r = WifiManager.class.getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class).invoke(wifi(), null, an);
            return Boolean.TRUE.equals(r);
        } catch (Throwable t) { return false; }
    }

    /** Punkt blendet Tethering per Systemeinstellung aus (persist.vendor.oem.function.tethering). */
    boolean tetheringErlaubt() {
        String v = sysProp("persist.vendor.oem.function.tethering");
        return v == null || v.isEmpty() || v.equals("enabled");
    }

    static String sysProp(String k) {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k); }
        catch (Throwable t) { return null; }
    }

    boolean usbSync() { return Settings.System.getInt(getContentResolver(), "plugged_int_usb", 0) != 0; }

    String netzTipp() {
        String op = null;
        try { op = tm.getNetworkOperatorName(); } catch (Exception ignored) { }
        if (flugmodus() || op == null || op.isEmpty()) return getString(R.string.not_available);
        String t = netzTyp();
        return t == null || t.equals(op) ? op : op + " " + t;
    }

    String netzTyp() {
        try {
            NetworkInfo ni = ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return null;
            if (ni.getType() == ConnectivityManager.TYPE_WIFI) return "Wi-Fi";
            if (ni.getType() != ConnectivityManager.TYPE_MOBILE) return null;
            switch (ni.getSubtype()) {
                case TelephonyManager.NETWORK_TYPE_GPRS: case TelephonyManager.NETWORK_TYPE_EDGE: case TelephonyManager.NETWORK_TYPE_CDMA:
                case TelephonyManager.NETWORK_TYPE_1xRTT: case TelephonyManager.NETWORK_TYPE_IDEN: return "2G";
                case TelephonyManager.NETWORK_TYPE_LTE: return "4G";
                case TelephonyManager.NETWORK_TYPE_UNKNOWN: return null;
                default: return "3G";
            }
        } catch (Exception e) { return null; }
    }

    // ---------- Benachrichtigungen (NotificationList des Originals) ----------

    List<Punkt.Item> eintraege() {
        List<Punkt.Item> it = new ArrayList<>();
        if (verpassteAnrufe > 0) it.add(new Punkt.Item(anrufeText(), null, "anrufe"));
        if (ungeleseneSms > 0) it.add(new Punkt.Item(smsText(), null, "sms"));
        AlarmManager.AlarmClockInfo w = null;
        try { w = ((AlarmManager) getSystemService(ALARM_SERVICE)).getNextAlarmClock(); } catch (Exception ignored) { }
        if (w != null) {
            Date d = new Date(w.getTriggerTime());
            String z = DateFormat.is24HourFormat(this) ? new SimpleDateFormat("HH:mm", Locale.getDefault()).format(d)
                : new SimpleDateFormat("h:mm a", Locale.getDefault()).format(d);
            it.add(new Punkt.Item(getString(R.string.alarm_at, z), tagVon(w.getTriggerTime()), "wecker"));
        }
        return it;
    }

    String anrufeText() { return getResources().getQuantityString(R.plurals.missed_calls, verpassteAnrufe, verpassteAnrufe); }
    String smsText() { return getResources().getQuantityString(R.plurals.new_messages, ungeleseneSms, ungeleseneSms); }

    String tagVon(long t) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        b.setTimeInMillis(t);
        int d = b.get(Calendar.DAY_OF_YEAR) - a.get(Calendar.DAY_OF_YEAR) + 365 * (b.get(Calendar.YEAR) - a.get(Calendar.YEAR));
        if (d == 0) return getString(R.string.today);
        if (d == 1) return getString(R.string.tomorrow);
        return new SimpleDateFormat(getString(R.string.long_date_pattern), Locale.getDefault()).format(new Date(t));
    }

    void meldungen() {
        List<Punkt.Item> it = eintraege();
        if (it.isEmpty()) { if (ansicht == MELDUNGEN) zeige(RUHE); return; }
        liste.set(it, ansicht == MELDUNGEN && liste.size() == it.size() ? liste.selected() : 0);
        kopf.invalidate();
    }

    void oeffneMeldung(String k) {
        switch (k) {
            case "anrufe": anrufliste(); break;
            case "sms": oeffne(start(NACHRICHTEN), komp("com.android.mms", "com.android.mms.ui.ConversationListMain"), start("com.android.mms")); break;
            case "wecker": oeffne(start(WECKER), komp("com.android.deskclock", "com.android.deskclock.AlarmMain"), new Intent(AlarmClock.ACTION_SHOW_ALARMS)); break;
        }
    }

    /**
     * Nur beim Zurueckkehren, beim Einschalten und wenn sich Anrufliste/SMS aendern; kein Dauerdienst.
     * Zaehlt im Hintergrund (zwei Abfragen an andere Prozesse), damit die Rueckkehr zur Uhr nicht stockt.
     */
    void zaehlen() {
        final Context c = getApplicationContext();
        new Thread(() -> {
            final int a = anzahl(c, CallLog.Calls.CONTENT_URI, CallLog.Calls.TYPE + "=" + CallLog.Calls.MISSED_TYPE + " AND " + CallLog.Calls.NEW + "=1");
            final int n = anzahl(c, Uri.parse("content://sms/inbox"), "read=0");
            runOnUiThread(() -> {
                if (a == verpassteAnrufe && n == ungeleseneSms) return;
                verpassteAnrufe = a; ungeleseneSms = n;
                if (ansicht == MELDUNGEN) meldungen();
                neuZeichnen();
            });
        }).start();
    }

    static int anzahl(Context ctx, Uri u, String wo) {
        try (Cursor c = ctx.getContentResolver().query(u, new String[]{"_id"}, wo, null, null)) { return c == null ? 0 : c.getCount(); }
        catch (Exception e) { return 0; }
    }

    // ---------- Starten, Waehlen ----------

    static Intent komp(String p, String c) { return new Intent(Intent.ACTION_MAIN).setClassName(p, c); }

    Intent start(String p) {
        try { return getPackageManager().getApplicationInfo(p, 0).enabled ? getPackageManager().getLaunchIntentForPackage(p) : null; }
        catch (Exception e) { return null; }
    }

    /** Dieselbe Absicht, aber an die eigene App gerichtet, falls sie sie annimmt; sonst null. */
    Intent eigen(Intent i, String p) {
        Intent j = new Intent(i).setPackage(p);
        try { return getPackageManager().resolveActivity(j, 0) != null ? j : null; } catch (Exception e) { return null; }
    }

    /** Erste Absicht, die klappt; fehlende (null) werden uebersprungen. */
    boolean oeffne(Intent... kandidaten) {
        for (Intent i : kandidaten) {
            if (i == null) continue;
            try { startActivity(new Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
            catch (Exception ignored) { }
        }
        hinweis(getString(R.string.app_not_installed));
        return false;
    }

    void waehle(String nummer) {
        Intent d = new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", nummer, null)).putExtra("fromActivity", "Launcher3");
        oeffne(eigen(d, TELEFON), d);
    }

    void anrufen(Uri u) {
        Intent c = new Intent(Intent.ACTION_CALL, u);
        try { startActivity(new Intent(eigen(c, TELEFON) != null ? eigen(c, TELEFON) : c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { if ("tel".equals(u.getScheme())) waehle(u.getSchemeSpecificPart()); }
    }

    void anrufliste() {
        Intent v = new Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE);
        oeffne(eigen(v, TELEFON), komp("com.android.dialer", "com.android.dialer.app.calllog.CallLogActivity"), v);
    }

    boolean imAnruf() {
        try { return tm.getCallState() != TelephonyManager.CALL_STATE_IDLE; } catch (Exception e) { return false; }
    }

    /** Zurueck zum Gespraech: unsere Telefon-App zeigt bei CALL_BUTTON waehrend eines Anrufs den Gespraechsbildschirm. */
    void zumAnruf() {
        Intent c = new Intent("android.intent.action.CALL_BUTTON");
        oeffne(eigen(c, TELEFON), c);
    }

    /** Wie das Original: Broadcast an Punkts Einstellungen; ohne Empfaenger direkt die Mailbox anrufen. */
    void mailbox() {
        Intent b = new Intent("launcher.intent.action.CALL_VOICEMAIL").setPackage(SETTINGS);
        try { if (!getPackageManager().queryBroadcastReceivers(b, 0).isEmpty()) { sendBroadcast(b); return; } }
        catch (Exception ignored) { }
        anrufen(Uri.parse("voicemail:"));
    }

    void neueNachricht(String nummer) {
        Intent s = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + (nummer == null ? "" : Uri.encode(nummer))));
        oeffne(eigen(s, NACHRICHTEN), s);
    }

    void neuerKontakt() {
        Intent n = new Intent(Intent.ACTION_INSERT).setType(ContactsContract.RawContacts.CONTENT_TYPE);
        oeffne(eigen(n, KONTAKTE), n);
    }

    /**
     * Kurzwahl lang 2-9: Punkts Einstellung shortcut_N ("Typ/..."): 0 anrufen, 1 SMS, 2 neue SMS, 3 neue Notiz,
     * 4 neuer Kontakt, 5 Mailbox, 6 App, 7 Bluetooth, 8 WLAN, 9 Tethering. Ohne Eintrag: Kurzwahl der eigenen Kontakte-App
     * (Settings.Global mp02_kurzN, dieselbe wie im Waehlfeld).
     */
    void kurzwahl(int n) {
        if (n == 1) { mailbox(); return; }
        String s = null;
        try { s = Settings.System.getString(getContentResolver(), "shortcut_" + n); } catch (Exception ignored) { }
        if (s == null || s.isEmpty()) {
            // Kurzwahl aus der eigenen Kontakte-App (Kontakt › Nummer › „Kurzwahl festlegen“ schreibt Settings.Global mp02_kurzN)
            String nr = null;
            try { nr = Settings.Global.getString(getContentResolver(), "mp02_kurz" + n); } catch (Exception ignored) { }
            if (nr == null || nr.isEmpty()) nr = prefs.getString("kurz" + n, "");
            if (nr.isEmpty()) waehle(String.valueOf(n)); else anrufen(Uri.fromParts("tel", nr, null));
            return;
        }
        switch (s.charAt(0)) {
            case '0': { String nr = kontaktNummer(s); if (nr.isEmpty()) waehle(String.valueOf(n)); else anrufen(Uri.fromParts("tel", nr, null)); break; }
            case '1': neueNachricht(kontaktNummer(s)); break;
            case '2': neueNachricht(null); break;
            case '3': oeffne(new Intent("saveNote"), start(NOTIZEN)); break;
            case '4': neuerKontakt(); break;
            case '5': mailbox(); break;
            case '6': { String[] t = s.split("/"); if (t.length >= 3) oeffne(komp(t[1], t[2])); break; }
            case '7': schalte("bt"); break;
            case '8': schalte("wlan"); break;
            case '9': schalte("tether"); break;
            default: waehle(String.valueOf(n));
        }
    }

    /** Wie im Original: die Zahl hinter dem letzten "/" ist die raw_contact_id. */
    String kontaktNummer(String s) {
        try {
            long id = Long.parseLong(s.substring(s.lastIndexOf('/') + 1).trim());
            try (Cursor c = getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                    ContactsContract.Data.RAW_CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                    new String[]{String.valueOf(id), ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE}, null)) {
                if (c != null && c.moveToFirst()) return c.getString(0) == null ? "" : c.getString(0);
            }
        } catch (Exception ignored) { }
        return "";
    }

    // ---------- Tasten ----------

    static char ziffer(int c) {
        if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) return (char) ('0' + c - KeyEvent.KEYCODE_0);
        if (c == KeyEvent.KEYCODE_STAR) return '*';
        if (c == KeyEvent.KEYCODE_POUND) return '#';
        return 0;
    }

    static boolean punkt(int c) { return c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER; }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_HOME) return true;
        if (e.getRepeatCount() == 0) lang = false;
        if (ansicht != RUHE) return listenTaste(c, e);
        if (punkt(c)) { if (e.getRepeatCount() == 0) zeige(MENUE); return true; }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: zeige(STATUS); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (!eintraege().isEmpty()) zeige(MELDUNGEN); return true;
            case KeyEvent.KEYCODE_CALL: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_F1: case KeyEvent.KEYCODE_F3:
                if (e.getRepeatCount() == 0) e.startTracking();
                return true;
        }
        if (ziffer(c) != 0) { if (e.getRepeatCount() == 0) e.startTracking(); return true; } // kurz oder lang: onKeyUp/onKeyLongPress
        return super.onKeyDown(c, e);
    }

    boolean listenTaste(int c, KeyEvent e) {
        if (punkt(c)) {
            if (e.getRepeatCount() > 0) return true;
            if (ansicht == STATUS) { e.startTracking(); return true; } // kurz = schalten, lang = Einstellungen
            Punkt.Item it = liste.current();
            if (it == null) return true;
            if (ansicht == MENUE && "ordner".equals(it.tag)) { menueSel = liste.selected(); imOrdner = true; ordnerSel = 0; menue(); return true; }
            if (ansicht == MENUE) { if (imOrdner) ordnerSel = liste.selected(); else menueSel = liste.selected(); oeffne((Intent) it.tag); }
            else oeffneMeldung((String) it.tag);
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (ansicht == MELDUNGEN && liste.selected() == 0) { zeige(RUHE); return true; } // wie das Original
                liste.move(-1); bewegt(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); bewegt(); return true;
            case KeyEvent.KEYCODE_POUND:   // im Ordner: App ins Menue holen oder wieder heraus (nur andere Telefone)
                if (ansicht == MENUE && imOrdner && !Punkt.MP02 && liste.current() != null) {
                    String p = pkt(liste.current());
                    Set<String> z = new HashSet<>(getSharedPreferences("menue", MODE_PRIVATE).getStringSet("zeigen", new HashSet<String>()));
                    boolean rein = z.add(p); if (!rein) z.remove(p);
                    getSharedPreferences("menue", MODE_PRIVATE).edit().putStringSet("zeigen", z).apply();
                    hinweis(getString(rein ? R.string.shown_in_menu : R.string.only_in_folder)); menue();
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (ansicht == MENUE && imOrdner) { imOrdner = false; menue(); return true; }   // aus dem Ordner zurueck ins Menue
                zeige(RUHE); return true;
        }
        return true;
    }

    void bewegt() {
        if (ansicht == MENUE) { if (imOrdner) ordnerSel = liste.selected(); else menueSel = liste.selected(); }
        if (ansicht == MELDUNGEN) kopf.invalidate();
    }

    @Override public boolean onKeyLongPress(int c, KeyEvent e) {
        if (ansicht == STATUS && punkt(c)) {
            lang = true;
            Punkt.Item it = liste.current();
            if (it != null) einstellung((String) it.tag);
            return true;
        }
        if (ansicht != RUHE) return false;
        lang = true;
        switch (c) {
            case KeyEvent.KEYCODE_POUND: hinweis(lautlos()); return true; // neu: lang # schaltet lautlos (Original: nichts)
            case KeyEvent.KEYCODE_STAR: case KeyEvent.KEYCODE_CALL: case KeyEvent.KEYCODE_BACK: return true;
            case KeyEvent.KEYCODE_F3: neuerKontakt(); return true;
            case KeyEvent.KEYCODE_F1: { // Original: Pigeon (Signal); sonst neue SMS
                Intent p = start("org.thoughtcrime.securesms");
                if (p != null) oeffne(p); else neueNachricht(null);
                return true;
            }
        }
        char z = ziffer(c);
        if (z == '0') { waehle("+"); return true; }
        if (z >= '1' && z <= '9') { kurzwahl(z - '0'); return true; }
        return super.onKeyLongPress(c, e);
    }

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        boolean kurz = e.isTracking() && !e.isCanceled() && !lang;
        if (ansicht == STATUS && punkt(c)) {
            Punkt.Item it = liste.current();
            if (kurz && it != null) schalte((String) it.tag);
            return true;
        }
        if (ansicht != RUHE || !kurz) return super.onKeyUp(c, e);
        switch (c) {
            case KeyEvent.KEYCODE_CALL: if (imAnruf()) zumAnruf(); else anrufliste(); return true;
            case KeyEvent.KEYCODE_BACK: if (imAnruf()) zumAnruf(); return true;
            case KeyEvent.KEYCODE_F1: oeffne(start(NACHRICHTEN), komp("com.android.mms", "com.android.mms.ui.ConversationListMain")); return true;
            case KeyEvent.KEYCODE_F3: oeffne(start(KONTAKTE), komp("com.android.contacts", "com.android.contacts.activities.SimcomPeopleActivity"), start("com.android.contacts")); return true;
        }
        char z = ziffer(c);
        if (z != 0) { waehle(String.valueOf(z)); return true; }
        return super.onKeyUp(c, e);
    }

    // ---------- Ruhebildschirm (idle_screen.xml) ----------

    String wochentag(Date d) {
        String w = new SimpleDateFormat("EEE", Locale.getDefault()).format(d);
        return w.endsWith(".") ? w.substring(0, w.length() - 1) : w;
    }

    String datum(Date d) { return new SimpleDateFormat(getString(R.string.idle_date_pattern), Locale.getDefault()).format(d); }

    String zeit(Date d) { return new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm", Locale.getDefault()).format(d); }

    final class Uhr extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;

        Uhr(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        /** Andere Telefone: derselbe Aufbau wie bei Punkt (Uhrzeit gross, Wochentag und Datum zweizeilig rechts daneben,
         *  Meldungen darunter), nur auf der Ankerlinie; vor der ersten Meldung der Punkt in der Signalfarbe, wenn etwas wartet. */
        void hoch(Canvas c) {
            float B = Punkt.grund(this, k);
            Date jetzt = new Date();
            boolean gestellt = jetzt.getTime() > 1704067200000L;
            String t = gestellt ? zeit(jetzt) : "--:--";
            // Schmale Seite (hohe Telefone): die Uhrzeit wird kleiner, bis Wochentag und Datum daneben Platz haben
            boolean zwoelf = !DateFormat.is24HourFormat(getContext());
            p.setTextSize(Punkt.ROW_T * k);
            float dw = gestellt ? Math.max(p.measureText(wochentag(jetzt)), p.measureText(datum(jetzt))) : 0;
            p.setTextSize(16 * k); float aw = zwoelf ? 2 * k + p.measureText("PM") : 0;
            float g = 77 * k; p.setTextSize(g);
            while (g > 48 * k && Punkt.FOCUS_X + p.measureText(t) + aw + 12 * k + dw > getWidth() - Punkt.FOCUS_X) { g -= 2 * k; p.setTextSize(g); }
            p.setColor(Punkt.FG);
            c.drawText(t, Punkt.FOCUS_X, B, p);
            float rechts = Punkt.FOCUS_X + p.measureText(t);
            if (zwoelf) {
                p.setTextSize(16 * k);
                c.drawText(Calendar.getInstance().get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM", rechts + 2 * k, B, p);
                rechts += aw;
            }
            p.setTextSize(Punkt.ROW_T * k);
            float dx = Math.min(Math.max(225 * k, rechts + 12 * k), Math.max(rechts + 12 * k, getWidth() - Punkt.FOCUS_X - dw));
            if (gestellt) { c.drawText(wochentag(jetzt), dx, B - 33 * k, p); c.drawText(datum(jetzt), dx, B - 1 * k, p); }
            p.setColor(Punkt.DIM);
            float y = B + 42 * k;
            boolean wartet = verpassteAnrufe > 0 || ungeleseneSms > 0;
            for (String s : zeilen()) {
                if (y > getHeight() - 4 * k) break;
                if (wartet && !s.startsWith(KREIS)) { Punkt.zustand(c, p, Punkt.FOCUS_X, y, Punkt.ROW_T * k, k); }
                wartet = false;
                s = zeichen(c, p, s, y, k);
                c.drawText(Punkt.fit(p, s, getWidth() - Punkt.ROW_X - Punkt.FOCUS_X), Punkt.ROW_X, y, p);
                y += Punkt.ROW_H * k;
            }
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            if (!Punkt.MP02) { hoch(c); return; }
            float tiefer = Punkt.tiefer(this, k);   // andere Telefone: Uhr auf derselben Ankerlinie wie die Listen (MP02: 0)
            if (!Punkt.MP02) tiefer += (Punkt.HEAD + Punkt.FOCUS_H * 0.74f - 120) * k;   // Grundlinie der Uhr = Grundlinie der Auswahl
            c.translate(0, tiefer);
            Date jetzt = new Date();
            p.setColor(Punkt.FG);
            p.setTextSize(77 * k);
            // Uhr noch nicht gestellt (nach dem Start ohne Netz steht sie auf 1970/2018): Striche statt 00:00
            boolean gestellt = jetzt.getTime() > 1704067200000L;
            String t = gestellt ? zeit(jetzt) : "--:--";
            c.drawText(t, 5 * k, 120 * k, p);
            float rechts = 5 * k + p.measureText(t);
            if (!DateFormat.is24HourFormat(getContext())) {
                p.setTextSize(16 * k);
                c.drawText(Calendar.getInstance().get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM", rechts + 2 * k, 120 * k, p);
                rechts += 2 * k + p.measureText("PM");
            }
            p.setTextSize(24 * k);
            float dx = Math.max(225 * k, rechts + 12 * k);
            if (gestellt) { c.drawText(wochentag(jetzt), dx, 87 * k, p); c.drawText(datum(jetzt), dx, 119 * k, p); }
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            float y = 162 * k;
            for (String s : zeilen()) {
                if (y > getHeight() - tiefer - 4 * k) break;
                s = zeichen(c, p, s, y, k);
                c.drawText(Punkt.fit(p, s, getWidth() - Punkt.ROW_X - 4), Punkt.ROW_X, y, p);
                y += Punkt.ROW_H * k;
            }
        }

        /** Zeilenanfang fuer die Weckzeit: davor steht Punkts Glocke (nachgezeichnet nach alarm_normal.png in SystemUI). */
        static final String GLOCKE = "\u0001", KREIS = "\u0002";
        /** Anzahl als Umriss-Kreis mit Zahl (Punkts Muster, Zahl 16), in der Spalte des Signalpunkts. */
        void kreis(Canvas c, Paint p, float x, float grund, float h, String n, float k) {
            float r = h * 0.42f, my = grund - h * 0.34f; int alt = p.getColor();
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * k); c.drawCircle(x + r, my, r - k, p);
            p.setStyle(Paint.Style.FILL); float ts = p.getTextSize(); p.setTextSize(16 * k * (n.length() > 1 ? 0.85f : 1));
            c.drawText(n, x + r - p.measureText(n) / 2, my + p.getTextSize() * 0.36f, p); p.setTextSize(ts); p.setColor(alt);
        }
        String zeichen(Canvas c, Paint p, String s, float y, float k) {
            if (s.startsWith(GLOCKE)) { glocke(c, p, Punkt.FOCUS_X, y, Punkt.ROW_T * k); return s.substring(1); }
            if (s.startsWith(KREIS)) { int e = s.indexOf(KREIS, 1); kreis(c, p, Punkt.FOCUS_X - 4 * k, y, Punkt.ROW_T * k, s.substring(1, e), k); return s.substring(e + 1); }
            return s;
        }
        void glocke(Canvas c, Paint p, float x, float grund, float h) {
            float hh = h * 0.62f, b = hh * 0.86f, o = grund - hh, mx = x + b / 2;
            android.graphics.Path g = new android.graphics.Path();
            g.moveTo(mx - b * 0.08f, o + hh * 0.08f);
            g.cubicTo(mx - b * 0.34f, o + hh * 0.12f, mx - b * 0.34f, o + hh * 0.5f, mx - b * 0.38f, o + hh * 0.66f);
            g.lineTo(mx - b * 0.5f, o + hh * 0.8f); g.lineTo(mx + b * 0.5f, o + hh * 0.8f); g.lineTo(mx + b * 0.38f, o + hh * 0.66f);
            g.cubicTo(mx + b * 0.34f, o + hh * 0.5f, mx + b * 0.34f, o + hh * 0.12f, mx + b * 0.08f, o + hh * 0.08f);
            g.close(); c.drawPath(g, p);
            c.drawCircle(mx, o + hh * 0.05f, b * 0.08f, p);
            c.drawRoundRect(new android.graphics.RectF(mx - b * 0.14f, o + hh * 0.88f, mx + b * 0.14f, o + hh), b * 0.1f, b * 0.1f, p);
        }

        /** Wie das Original: Benachrichtigungen, Netzproblem, Akku nur wenn er laedt oder knapp ist. */
        List<String> zeilen() {
            List<String> z = new ArrayList<>();
            if (meldung != null && SystemClock.uptimeMillis() - meldungSeit < 3000) z.add(meldung);
            String hinweis = null;
            if (verpassteAnrufe > 0 && ungeleseneSms > 0) // neu: bei nur einer Art steht sie direkt da
                hinweis = getString(R.string.n_notifications, verpassteAnrufe + ungeleseneSms);
            else if (verpassteAnrufe > 0) hinweis = anrufeText();
            else if (ungeleseneSms > 0) hinweis = smsText();
            if (hinweis != null) {
                // andere Telefone, wie Punkt: die Anzahl im Kreis vor der Zeile (statt Zahl im Text); wahlweise unser Signalpunkt
                if (!Punkt.MP02 && !Punkt.ruheSignal(Start.this))
                    { String t = hinweis.replaceFirst("^\\d+\\s*", ""); if (!t.isEmpty()) t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
                      hinweis = KREIS + (verpassteAnrufe + ungeleseneSms) + KREIS + t; }
                z.add(hinweis);
            }
            String n = netzHinweis();
            if (n != null) z.add(n);
            if (voll || (laedt && akku == 100)) z.add(getString(R.string.fully_charged));
            else if (laedt && akku >= 0) z.add(getString(R.string.charging_percent, akku));
            else if (akku >= 0 && akku <= 5) z.add(getString(R.string.very_low_battery, akku));
            else if (akku >= 0 && akku <= 10) z.add(getString(R.string.low_battery, akku));
            if (z.size() < 3 && ((AudioManager) getSystemService(AUDIO_SERVICE)).getRingerMode() != AudioManager.RINGER_MODE_NORMAL)
                z.add(getString(R.string.silent_on)); // neu: es gibt keine Statusleiste
            if (!Punkt.MP02) ruhig(z, Punkt.ruheHinweise(Start.this)); // andere Telefone: die hohe Seite ruhig fuellen
            return z;
        }

        /** Andere Telefone: bis zu drei graue Zeilen unter der Uhr – naechster Wecker, Wetter jetzt (aus /sdcard/MP02/wetter.txt). */
        void ruhig(List<String> z, int stufe) {
            if (stufe >= 1 && z.size() < 3) {
                AlarmManager.AlarmClockInfo w = null;
                try { w = ((AlarmManager) getSystemService(ALARM_SERVICE)).getNextAlarmClock(); } catch (Exception ignored) { }
                if (w != null && w.getTriggerTime() - System.currentTimeMillis() < 24 * 3600000L)
                    z.add(GLOCKE + zeit(new Date(w.getTriggerTime()))); // wie Punkts Statusmenue: Glocke, dann die Weckzeit
            }
            if (stufe == 3 && z.size() < 4) { // Weltuhr: je Ort eine Zeile („Tokio 22:54“), bis vier Zeilen voll sind
                List<String> b = new ArrayList<>();
                try (android.database.Cursor cu = getContentResolver().query(android.net.Uri.parse("content://de.schlenstedt.mp02.wecker.welt"), null, null, null, null)) {
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(DateFormat.is24HourFormat(Start.this) ? "H:mm" : "h:mm a", Locale.getDefault());
                    while (cu != null && cu.moveToNext()) {
                        f.setTimeZone(java.util.TimeZone.getTimeZone(cu.getString(1)));
                        b.add(cu.getString(0) + " " + f.format(new Date()));
                    }
                } catch (Exception ignored) { }
                for (String o : b) if (z.size() < 4) z.add(o);
            }
            if (stufe == 2 && z.size() < 3) {
                java.io.File f = new java.io.File(android.os.Environment.getExternalStorageDirectory(), "MP02/wetter.txt");
                if (f.isFile() && System.currentTimeMillis() - f.lastModified() < 6 * 3600000L) {
                    try {
                        String ort = null, jetzt = null;
                        for (String l : new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").split("\n")) {
                            if (l.startsWith("ort=")) ort = l.substring(4);
                            else if (l.startsWith("jetzt=")) jetzt = l.substring(6);
                        }
                        if (jetzt != null) z.add(ort != null && !ort.isEmpty() && !ort.startsWith("@") ? jetzt + " · " + ort : jetzt);
                    } catch (Exception ignored) { }
                }
            }
        }
    }

    String netzHinweis() {
        if (flugmodus()) return getString(R.string.airplane_mode);
        int sim;
        try { sim = tm.getSimState(); } catch (Exception e) { return null; }
        if (sim == TelephonyManager.SIM_STATE_ABSENT) return getString(R.string.no_sim);
        if (sim != TelephonyManager.SIM_STATE_READY) return null;
        int d = dienst;
        if (d < 0) try { ServiceState s = tm.getServiceState(); if (s != null) d = s.getState(); } catch (Exception ignored) { }
        if (d < 0 || d == ServiceState.STATE_IN_SERVICE) return null;
        return getString(d == ServiceState.STATE_OUT_OF_SERVICE ? R.string.no_service : R.string.no_signal);
    }

    /** Kleine Uhr ueber der Benachrichtigungsliste (im Original die Kopfzeile, in die die grosse Uhr schrumpft). */
    final class Kopf extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;

        Kopf(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT); }

        @Override protected void onDraw(Canvas c) {
            float y = (Punkt.kopf(liste.getHeight() / k) - (liste.selected() + 1) * Punkt.ROW_H + Punkt.ROW_H * 0.72f) * k;
            if (y < 20 * k) return;
            Date d = new Date();
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            // wie bei Punkt: links die Uhrzeit, rechts das Datum
            c.drawText(zeit(d), Punkt.ROW_X, y, p);
            String r = datum(d);
            c.drawText(r, getWidth() - 6 * k - p.measureText(r), y, p);
        }
    }
}
