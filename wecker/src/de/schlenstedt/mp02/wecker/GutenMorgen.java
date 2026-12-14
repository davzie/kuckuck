package de.schlenstedt.mp02.wecker;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * „Guten Morgen“ nach dem Wecker: Gruss mit Datum, Wetter von heute, die ersten Termine, Akku.
 * Daten aus zwei kleinen Dateien, die die anderen Apps schreiben (kein Netz, keine Abfrage hier):
 *   /sdcard/MP02/wetter.txt – vom Wetter bei jedem Laden
 *   /sdcard/MP02/heute.txt  – vom Kalender bei jedem Abgleich
 * Punkt, Zurueck oder 0 schliesst. Nach 3 Minuten geht der Bildschirm wie sonst aus.
 */
public class GutenMorgen extends Activity {
    static final String ORDNER = "MP02";
    Anzeige anzeige;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); // Bildschirm nicht selbst einschalten: erscheint beim ersten Blick aufs Telefon
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        anzeige = new Anzeige(this);
        setContentView(anzeige);
        anzeige.requestFocus();
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); anzeige.lesen(); anzeige.invalidate(); }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_0:
                finish(); return true;
            default: return super.onKeyDown(c, e);
        }
    }

    static File datei(String name) { return new File(new File(Environment.getExternalStorageDirectory(), ORDNER), name); }

    static List<String> zeilen(File f) {
        List<String> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String s;
            while ((s = r.readLine()) != null && l.size() < 200) l.add(s);
        } catch (Exception ignored) { }
        return l;
    }

    /** Wetter von heute aus wetter.txt („tag.JJJJ-MM-TT=Text|min|max|Regen“, „ort=…“, „jetzt=…“, „zeit=…“). */
    String[] wetter() {
        String heute = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        String ort = "", tag = null, jetzt = null;
        long zeit = 0;
        for (String z : zeilen(datei("wetter.txt"))) {
            int p = z.indexOf('=');
            if (p < 0) continue;
            String k = z.substring(0, p), v = z.substring(p + 1);
            if (k.equals("ort")) ort = v;
            else if (k.equals("jetzt")) jetzt = v;
            else if (k.equals("zeit")) try { zeit = Long.parseLong(v); } catch (Exception ignored) { }
            else if (k.equals("tag." + heute)) tag = v;
        }
        if (tag == null) return null;
        String[] t = tag.split("\\|");
        if (t.length < 4) return null;
        String zeile1 = t[0] + " · " + t[1] + "/" + t[2];
        String zeile2 = getString(R.string.rain_percent, t[3]) + (ort.isEmpty() ? "" : " · " + ort);
        // „jetzt“ nur, wenn die Daten frisch sind (unter 3 Stunden)
        if (jetzt != null && System.currentTimeMillis() - zeit < 3 * 3600000L) zeile2 = getString(R.string.now_value, jetzt) + " · " + zeile2;
        return new String[]{zeile1, zeile2};
    }

    /** Termine von heute aus heute.txt („start\tende\tganztags\tTitel\tOrt“), hoechstens n. */
    List<String> termine(int n) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long von = k.getTimeInMillis(), bis = von + 86400000L, jetzt = System.currentTimeMillis();
        List<String> l = new ArrayList<>();
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());
        for (String z : zeilen(datei("heute.txt"))) {
            if (z.startsWith("#")) continue;
            String[] t = z.split("\t", -1);
            if (t.length < 4) continue;
            try {
                long s = Long.parseLong(t[0]), e = Long.parseLong(t[1]);
                boolean ganz = "1".equals(t[2]);
                if (s >= bis || e <= von) continue;
                if (!ganz && e <= jetzt) continue; // schon vorbei
                l.add((ganz ? getString(R.string.all_day) : hm.format(new Date(s))) + " " + t[3]);
                if (l.size() >= n) break;
            } catch (Exception ignored) { }
        }
        return l;
    }

    static int akku(Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return -1;
        int l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        return l < 0 ? -1 : l * 100 / Math.max(1, s);
    }

    final class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;
        String gruss, datum, akku;
        String[] wetter;
        List<String> termine = new ArrayList<>();

        Anzeige(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void lesen() {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            gruss = getString(h < 11 ? R.string.good_morning : h < 18 ? R.string.good_day : R.string.good_evening);
            datum = new SimpleDateFormat(getString(R.string.long_date_pattern), Locale.getDefault()).format(new Date());
            wetter = wetter();
            termine = termine(3);
            int a = akku(getContext());
            akku = a < 0 ? "" : getString(R.string.battery_percent, a);
        }

        void zeile(Canvas c, String s, float x, float y, float groesse, int farbe) {
            p.setTextSize(groesse * k); p.setColor(farbe);
            c.drawText(Punkt.fit(p, s, getWidth() - x - 5), x, y, p);
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            if (gruss == null) lesen();
            float y = 44 * k;
            zeile(c, gruss, Punkt.FOCUS_X, y, Punkt.FOCUS_T, Punkt.FG);
            y += 26 * k;
            zeile(c, datum, Punkt.ROW_X, y, 20, Punkt.DIM);
            y += 32 * k;
            if (wetter != null) {
                zeile(c, wetter[0], Punkt.ROW_X, y, Punkt.ROW_T, Punkt.FG); y += 22 * k;
                zeile(c, wetter[1], Punkt.ROW_X, y, 16, Punkt.DIM); y += 28 * k;
            } else { zeile(c, getString(R.string.weather_no_data), Punkt.ROW_X, y, 16, Punkt.DIM); y += 26 * k; }
            if (termine.isEmpty()) { zeile(c, getString(R.string.no_events_today), Punkt.ROW_X, y, 18, Punkt.DIM); y += 24 * k; }
            for (String t : termine) {
                if (y > getHeight() - 26 * k) break;
                zeile(c, t, Punkt.ROW_X, y, 18, Punkt.FG); y += 22 * k;
            }
            p.setTextSize(15 * k); p.setColor(Punkt.DIM);
            c.drawText(Punkt.fit(p, akku, getWidth() - 10), Punkt.ROW_X, getHeight() - 6 * k, p);
        }
    }
}
