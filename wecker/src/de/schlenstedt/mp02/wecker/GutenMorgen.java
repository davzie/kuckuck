package de.schlenstedt.mp02.wecker;

import android.app.Activity;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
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
 * „Guten Morgen“ nach dem Wecker: Gruss mit Datum, darunter das Wetter von heute und die Termine, eine Zeile je Sache.
 * Hoch/runter macht eine Zeile gross; Temperatur, Regen oder Uhrzeit stehen dann klein darueber.
 * Daten aus zwei kleinen Dateien, die die anderen Apps schreiben (kein Netz, keine Abfrage hier):
 *   /sdcard/MP02/wetter.txt – vom Wetter bei jedem Laden
 *   /sdcard/MP02/heute.txt  – vom Kalender bei jedem Abgleich
 * Punkt, Zurueck oder 0 schliesst. Nach 3 Minuten geht der Bildschirm wie sonst aus.
 */
public class GutenMorgen extends Activity {
    static final String ORDNER = "MP02";
    Punkt.Liste liste;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); // Bildschirm nicht selbst einschalten: erscheint beim ersten Blick aufs Telefon
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
        liste.requestFocus();
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); fuellen(); }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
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

    /** Wetter von heute aus wetter.txt („tag.JJJJ-MM-TT=Text|min|max|Regen“): Lage und Regen; leer ohne Daten. */
    List<Punkt.Item> wetter() {
        String heute = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        String tag = null;
        for (String z : zeilen(datei("wetter.txt"))) {
            int p = z.indexOf('=');
            if (p < 0) continue;
            String k = z.substring(0, p), v = z.substring(p + 1);
            if (k.equals("tag." + heute)) tag = v;
        }
        if (tag == null) return new ArrayList<>();
        String[] t = tag.split("\\|");
        if (t.length < 4) return new ArrayList<>();
        List<Punkt.Item> l = new ArrayList<>();
        l.add(MainActivity.wert(getString(R.string.from_to, t[1].replace("°", "").trim(), t[2].replace("°", "").trim()), t[0], "wetter"));
        if (!t[3].trim().isEmpty() && !t[3].trim().equals("0")) l.add(MainActivity.wert(getString(R.string.rain), t[3].trim() + " %", "wetter"));
        return l;
    }

    /** Termine von heute aus heute.txt („start\tende\tganztags\tTitel\tOrt“), hoechstens n. */
    List<Punkt.Item> termine(int n) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long von = k.getTimeInMillis(), bis = von + 86400000L, jetzt = System.currentTimeMillis();
        List<Punkt.Item> l = new ArrayList<>();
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
                l.add(MainActivity.wert(ganz ? getString(R.string.all_day) : hm.format(new Date(s)), t[3], "termin"));
                if (l.size() >= n) break;
            } catch (Exception ignored) { }
        }
        return l;
    }

    void fuellen() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        List<Punkt.Item> it = new ArrayList<>();
        Punkt.Item gruss = new Punkt.Item(getString(h < 11 ? R.string.good_morning : h < 18 ? R.string.good_day : R.string.good_evening), null, "gruss");
        gruss.ueber = new SimpleDateFormat(getString(R.string.long_date_pattern), Locale.getDefault()).format(new Date());
        it.add(gruss);
        it.addAll(wetter());
        List<Punkt.Item> t = termine(10);
        if (t.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_events_today), null, "termin"));
        it.addAll(t);
        liste.set(it, liste.selected());
    }
}
