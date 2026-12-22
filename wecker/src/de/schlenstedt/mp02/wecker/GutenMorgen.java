package de.schlenstedt.mp02.wecker;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Ruhe;
import de.schlenstedt.mp02.ui.Zeichen;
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
 * „Guten Morgen“ nach dem Wecker, wie der Bildschirm des iPhones: Uhr und Datum, der Gruss, ein Satz zum Wetter von heute und
 * der Nacht, darunter Zeichen und Temperatur. Bleibt stehen, bis man ihn schliesst: Punkt, Zurueck oder 0; dann gleitet die Uhr
 * an ihren Platz auf dem Ruhebildschirm. Ohne Wetter steht die Uhr von Anfang an dort und darunter nur der Gruss.
 * Runter zeigt den Tag: Wetter und Termine, eine Zeile je Sache; Zurueck fuehrt wieder zum Gruss.
 * Daten: Morgenwetter (frisch oder /sdcard/MP02/wetter.txt) und /sdcard/MP02/heute.txt, vom Kalender bei jedem Abgleich.
 */
public class GutenMorgen extends Activity {
    static final String ORDNER = "MP02";
    static final long HOECHSTENS = 4 * 3600000L; // danach ist der Morgen vorbei
    Punkt.Liste liste;
    Gruss gruss;
    long seit;
    boolean geht;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true); // Bildschirm nicht selbst einschalten: erscheint beim ersten Blick aufs Telefon
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        seit = System.currentTimeMillis();
        gruss = new Gruss(this);
        liste = new Punkt.Liste(this);
        liste.setVisibility(View.GONE);
        FrameLayout f = new FrameLayout(this);
        f.addView(gruss); f.addView(liste);
        setContentView(f);
        gruss.requestFocus();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); seit = System.currentTimeMillis(); tag(false); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        if (Math.abs(System.currentTimeMillis() - seit) > HOECHSTENS) { finish(); return; }
        Morgenwetter.horcher = this::fuellen;
        fuellen();
        Morgenwetter.holen(this);
    }

    @Override protected void onPause() { super.onPause(); Morgenwetter.horcher = null; }

    boolean imTag() { return liste.getVisibility() == View.VISIBLE; }

    void tag(boolean an) {
        liste.setVisibility(an ? View.VISIBLE : View.GONE);
        gruss.setVisibility(an ? View.GONE : View.VISIBLE);
        (an ? liste : gruss).requestFocus();
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (geht) return true;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (imTag()) { if (liste.selected() == 0) tag(false); else liste.move(-1); }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (imTag()) liste.move(1); else tag(true);
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (imTag()) { tag(false); return true; }
                schliessen(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_0:
                schliessen(); return true;
            default: return super.onKeyDown(c, e);
        }
    }

    void schliessen() {
        geht = true;
        tag(false);
        gruss.gehen(() -> { finish(); overridePendingTransition(0, 0); });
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

    /** Wetter von heute: Lage, Regen und Nacht; leer ohne Daten. */
    List<Punkt.Item> wetter(Morgenwetter w) {
        List<Punkt.Item> l = new ArrayList<>();
        if (w == null) return l;
        l.add(MainActivity.wert(getString(R.string.from_to, w.min.replace("°", ""), w.max.replace("°", "")), w.heute, "wetter"));
        if (w.regen > 0) l.add(MainActivity.wert(getString(R.string.rain), w.regen + " %", "wetter"));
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

    static int gruss() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h < 11 ? R.string.good_morning : h < 18 ? R.string.good_day : R.string.good_evening;
    }

    void fuellen() {
        Morgenwetter w = Morgenwetter.lesen();
        gruss.wetter(w);
        List<Punkt.Item> it = new ArrayList<>(wetter(w));
        List<Punkt.Item> t = termine(10);
        if (t.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_events_today), null, "termin"));
        it.addAll(t);
        liste.set(it, liste.selected());
    }

    /** Der Gruss: Uhr und Datum wie auf dem Ruhebildschirm, nur hoeher, damit Gruss und Wetter darunter passen. */
    static final class Gruss extends Ruhe {
        static final float HOCH = -56;
        Morgenwetter w;
        float da = 1; // wie weit Gruss und Wetter zu sehen sind
        ValueAnimator lauf;

        Gruss(Context c) { super(c); }

        void wetter(Morgenwetter neu) {
            boolean kam = w == null && neu != null;
            w = neu;
            float ziel = neu == null || !Punkt.MP02 ? 0 : HOCH;
            if (lauf != null) lauf.cancel();
            if (kam && isLaidOut() && versatz != ziel) fahren(versatz, ziel, false, null); // Wetter kommt nach: die Uhr macht Platz
            else versatz = ziel;
            invalidate();
        }

        void gehen(Runnable danach) { if (lauf != null) lauf.cancel(); fahren(versatz, 0, true, danach); }

        private void fahren(float von, float bis, boolean weg, Runnable danach) {
            lauf = ValueAnimator.ofFloat(0, 1).setDuration(270);
            final boolean[] ab = {false};
            lauf.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                versatz = von + (bis - von) * t;
                da = weg ? Math.max(0, 1 - 1.6f * t) : t;
                invalidate();
            });
            lauf.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationCancel(Animator a) { ab[0] = true; if (!weg) da = 1; }
                @Override public void onAnimationEnd(Animator a) { if (danach != null && !ab[0]) danach.run(); }
            });
            lauf.start();
        }

        private int hell(int farbe) { return (farbe & 0x00ffffff) | (Math.round((farbe >>> 24) * da) << 24); }

        @Override protected void darunter(Canvas c, float grund, float unten) {
            if (da <= 0) return;
            float x = Punkt.FOCUS_X, b = getWidth() - 2 * Punkt.FOCUS_X;
            float y = grund + (w == null ? 54 : 51) * k;
            text(c, getContext().getString(gruss()), x, y, 40, hell(Punkt.FG), b);
            if (w == null) return;
            y += 32 * k;
            p.setTextSize(Punkt.ROW_T * k);
            for (String z : satz(b)) { text(c, z, x, y, Punkt.ROW_T, hell(Punkt.DIM), b); y += 29 * k; }
            y += 17 * k;
            int code = w.jetztCode >= 0 ? w.jetztCode : w.code;
            p.setColor(hell(Punkt.FG));
            if (code >= 0) {
                Zeichen.wetter(c, p, x, y, 32 * k, code, w.jetztCode < 0 || w.hell, Punkt.BG);
                x += Zeichen.wetterBreite(32 * k) + 12 * k;
            }
            String grad = w.jetzt != null ? w.jetzt : getContext().getString(R.string.from_to, w.min.replace("°", ""), w.max.replace("°", ""));
            text(c, grad, x, y, 40, hell(Punkt.FG), getWidth() - x);
        }

        /** Je eine Zeile fuer den Tag und die Nacht; wird es zu lang, faellt erst „Heute“ weg, dann die Lage der Nacht. */
        private List<String> satz(float b) {
            Context c = getContext();
            List<String> s = new ArrayList<>();
            s.add(passend(b, c.getString(R.string.morning_day, w.heute, w.max), gross(c.getString(R.string.morning_day_short, w.heute, w.max)), c.getString(R.string.morning_day_only, w.max)));
            if (w.nacht != null) s.add(passend(b, c.getString(R.string.morning_night, w.nacht, w.nachtMin), c.getString(R.string.morning_night_short, w.nachtMin)));
            return s;
        }

        private String passend(float b, String... s) {
            for (String t : s) if (p.measureText(t) <= b) return t;
            return s[s.length - 1];
        }

        private static String gross(String s) { return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.getDefault()) + s.substring(1); }
    }
}
