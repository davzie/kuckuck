package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.provider.Settings;
import java.util.Calendar;

/**
 * Helligkeit nach Tageszeit. Das MP02 hat keinen Lichtsensor; stattdessen rechnet der Helfer Sonnenauf- und
 * -untergang selbst aus (ohne Netz, ohne Ortung, fuer Leipzig) und setzt die
 * Helligkeit jedes Mal, wenn der Bildschirm angeht: tags die gewaehlte Stufe, in der Daemmerung Stufe 3, nachts Stufe 1.
 * Kostet nur eine Rechnung beim Einschalten des Bildschirms.
 */
final class Hell {
    static final int[] STUFE = {1, 12, 40, 110, 255};
    static final double LAT = 51.34, LON = 12.37;

    static int stufe(Context c) {
        int v = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 110);
        int best = 0;
        for (int i = 0; i < STUFE.length; i++) if (Math.abs(STUFE[i] - v) < Math.abs(STUFE[best] - v)) best = i;
        return best + 1;
    }

    static void setze(Context c, int s) {
        s = Math.max(1, Math.min(STUFE.length, s));
        try {
            Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, STUFE[s - 1]);
        } catch (Exception ignored) { }
    }

    /** Beim Einschalten des Bildschirms: Stufe nach Sonnenstand, falls eingeschaltet. */
    static void auto(Context c) {
        if (!Einstellungen.get(c, Einstellungen.HELL_AUTO)) return;
        int tag = Einstellungen.p(c).getInt("hell_tag", 3);
        double[] sun = sonne(Calendar.getInstance());
        Calendar now = Calendar.getInstance();
        double h = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0;
        int s;
        if (Double.isNaN(sun[0])) s = tag;                                   // Polartag/-nacht: nichts verstellen
        else if (h >= sun[0] + 0.5 && h <= sun[1] - 0.5) s = tag;            // Tag
        else if (h >= sun[0] - 0.5 && h <= sun[1] + 0.5) s = Math.min(tag, 3); // Daemmerung
        else s = 1;                                                           // Nacht
        if (s != stufe(c)) setze(c, s);
    }

    /** Ist gerade heller Tag? (Dann gilt eine Handeinstellung als Tagesstufe.) */
    static boolean istTag() {
        double[] s = sonne(Calendar.getInstance());
        Calendar n = Calendar.getInstance();
        double h = n.get(Calendar.HOUR_OF_DAY) + n.get(Calendar.MINUTE) / 60.0;
        return Double.isNaN(s[0]) || (h >= s[0] + 0.5 && h <= s[1] - 0.5);
    }

    /** Sonnenauf- und -untergang in lokalen Stunden (NOAA-Naeherung, auf wenige Minuten genau). */
    static double[] sonne(Calendar d) {
        int n = d.get(Calendar.DAY_OF_YEAR);
        double g = 2 * Math.PI / 365 * (n - 1);
        double eq = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g));
        double decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g)
                + 0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
        double lat = Math.toRadians(LAT);
        double cosH = Math.cos(Math.toRadians(90.833)) / (Math.cos(lat) * Math.cos(decl)) - Math.tan(lat) * Math.tan(decl);
        if (cosH > 1 || cosH < -1) return new double[]{Double.NaN, Double.NaN};
        double ha = Math.toDegrees(Math.acos(cosH));
        double tz = (d.get(Calendar.ZONE_OFFSET) + d.get(Calendar.DST_OFFSET)) / 60000.0; // Minuten
        double rise = (720 - 4 * (LON + ha) - eq + tz) / 60.0;
        double set = (720 - 4 * (LON - ha) - eq + tz) / 60.0;
        return new double[]{rise, set};
    }
}
