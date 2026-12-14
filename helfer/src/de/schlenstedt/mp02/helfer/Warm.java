package de.schlenstedt.mp02.helfer;

import android.content.Context;
import android.provider.Settings;

/**
 * Warmes Licht ueber Androids eingebautes Nachtlicht. Laut Systemkonfiguration des MP02 ist es vorhanden und wird
 * vom Anzeigechip selbst gerechnet (kein Mehrverbrauch); Punkt zeigt es nur nirgends an.
 * Modi: 0 aus, 1 immer, 2 nach Sonnenstand (der Helfer schaltet beim Einschalten des Bildschirms um).
 */
final class Warm {
    static final String MODUS = "warm_modus", STAERKE = "warm_staerke";
    static final int[] KELVIN = {4082, 3339, 2596}; // leicht, mittel, stark (Androids Spanne 2596–4082 K)

    /** Ohne eigene Wahl gilt, was im System steht (z. B. per USB eingeschaltet), damit die Anzeige stimmt. */
    static int modus(Context c) {
        android.content.SharedPreferences p = Einstellungen.p(c);
        if (p.contains(MODUS)) return p.getInt(MODUS, 0);
        return Settings.Secure.getInt(c.getContentResolver(), "night_display_activated", 0) == 1 ? 1 : 0;
    }
    static int staerke(Context c) { return Einstellungen.p(c).getInt(STAERKE, 1); }

    static void setze(Context c, boolean an) {
        // nur schreiben, was sich aendert (jedes Schreiben weckt die Einstellungs-Datenbank und die Farbberechnung)
        try {
            putWenn(c, "night_display_auto_mode", 0);
            putWenn(c, "night_display_color_temperature", KELVIN[staerke(c)]);
            putWenn(c, "night_display_activated", an ? 1 : 0);
        } catch (Exception ignored) { }
    }

    private static void putWenn(Context c, String k, int v) {
        if (Settings.Secure.getInt(c.getContentResolver(), k, -1) != v) Settings.Secure.putInt(c.getContentResolver(), k, v);
    }

    /** Beim Einschalten des Bildschirms und nach jeder Aenderung in den Einstellungen. */
    static void auto(Context c) {
        int m = modus(c);
        if (m == 0) setze(c, false);
        else if (m == 1) setze(c, true);
        else setze(c, !Hell.istTag());
    }
}
