package de.schlenstedt.mp02.wecker;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Weltuhr im Punkt-Stil, fuer andere Telefone (auf dem MP02 oeffnet der Wecker Punkts eigene Weltuhr).
 * Eine feste Liste von Orten von West nach Ost; die Uhrzeit steht im Namen, der Abstand zur eigenen Zeit darunter.
 */
public class Welt extends Activity {
    static final String[][] ORTE = {
        {"Los Angeles", "America/Los_Angeles"}, {"Mexiko-Stadt|Mexico City", "America/Mexico_City"}, {"New York", "America/New_York"},
        {"São Paulo", "America/Sao_Paulo"}, {"London", "Europe/London"}, {"Zürich|Zurich", "Europe/Zurich"}, {"Berlin", "Europe/Berlin"},
        {"Istanbul", "Europe/Istanbul"}, {"Kairo|Cairo", "Africa/Cairo"}, {"Nairobi", "Africa/Nairobi"}, {"Dubai", "Asia/Dubai"},
        {"Teheran|Tehran", "Asia/Tehran"}, {"Duschanbe|Dushanbe", "Asia/Dushanbe"}, {"Delhi", "Asia/Kolkata"}, {"Bangkok", "Asia/Bangkok"},
        {"Shanghai", "Asia/Shanghai"}, {"Tokio|Tokyo", "Asia/Tokyo"}, {"Sydney", "Australia/Sydney"}, {"Auckland", "Pacific/Auckland"}};
    Punkt.Liste liste;
    final Runnable takt = new Runnable() { @Override public void run() { fill(liste.selected()); liste.postDelayed(this, 60050 - System.currentTimeMillis() % 60000); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
        // mit dem Ort beginnen, der der eigenen Zeit am naechsten liegt
        int start = 0; long best = Long.MAX_VALUE, jetzt = System.currentTimeMillis();
        for (int i = 0; i < ORTE.length; i++) {
            long d = Math.abs(TimeZone.getTimeZone(ORTE[i][1]).getOffset(jetzt) - TimeZone.getDefault().getOffset(jetzt));
            if (d < best) { best = d; start = i; }
        }
        fill(start);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); liste.removeCallbacks(takt); takt.run(); }
    @Override protected void onPause() { super.onPause(); liste.removeCallbacks(takt); }

    void fill(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        long jetzt = System.currentTimeMillis();
        SimpleDateFormat f = new SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this) ? "H:mm" : "h:mm a", Locale.getDefault());
        SimpleDateFormat tag = new SimpleDateFormat("EEEE", Locale.getDefault());
        for (String[] o : ORTE) {
            TimeZone z = TimeZone.getTimeZone(o[1]);
            f.setTimeZone(z); tag.setTimeZone(z);
            String[] n = o[0].split("\\|");
            String name = n.length > 1 && !Punkt.de() ? n[1] : n[0];
            int min = (z.getOffset(jetzt) - TimeZone.getDefault().getOffset(jetzt)) / 60000;
            String ab = min == 0 ? Punkt.t("gleiche Zeit", "same time")
                : (min > 0 ? "+" : "−") + (Math.abs(min) % 60 == 0 ? String.valueOf(Math.abs(min) / 60) : String.format(Locale.getDefault(), "%.1f", Math.abs(min) / 60f)) + " " + Punkt.t("Std.", "h");
            it.add(new Punkt.Item(name + "  " + f.format(new Date(jetzt)), tag.format(new Date(jetzt)) + " · " + ab, o[1]));
        }
        liste.set(it, sel);
        liste.invalidate();
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: return true;
            case KeyEvent.KEYCODE_BACK: finish(); return true;
        }
        return super.onKeyDown(c, e);
    }
}
