package de.schlenstedt.mp02.helfer;

import android.content.Context;

/**
 * Anleitung aller Tastenkuerzel – Punkts eingebaute (aus deren Programmcode ausgelesen) und unsere.
 * Die Texte stehen in res/values/strings.xml (Englisch) und res/values-de/strings.xml (Deutsch):
 * kuerzel_bereiche = Namen der Bereiche, kuerzel_0 … kuerzel_17 = je Bereich abwechselnd Taste, Wirkung.
 * Wirkung hoechstens etwa 28 Zeichen (Bildschirmbreite). Dieselben Angaben stehen in ANLEITUNG.md im Projekt.
 */
final class Kuerzel {
    private static final int[] TASTEN = {
        R.array.kuerzel_0, R.array.kuerzel_1, R.array.kuerzel_2, R.array.kuerzel_3, R.array.kuerzel_4, R.array.kuerzel_5, R.array.kuerzel_6, R.array.kuerzel_7, R.array.kuerzel_8, R.array.kuerzel_9, R.array.kuerzel_10, R.array.kuerzel_11, R.array.kuerzel_12, R.array.kuerzel_13, R.array.kuerzel_14, R.array.kuerzel_15, R.array.kuerzel_16, R.array.kuerzel_17
    };

    private Kuerzel() { }

    static String[] bereiche(Context c) { return c.getResources().getStringArray(R.array.kuerzel_bereiche); }

    /** {Taste, Wirkung} je Zeile fuer den Bereich i. */
    static String[][] tasten(Context c, int i) {
        String[] a = c.getResources().getStringArray(TASTEN[i]);
        String[][] r = new String[a.length / 2][];
        for (int j = 0; j < r.length; j++) r[j] = new String[]{a[2 * j], a[2 * j + 1]};
        return r;
    }
}
