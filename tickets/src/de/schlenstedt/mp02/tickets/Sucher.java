package de.schlenstedt.mp02.tickets;

/**
 * Findet den Strichcode in einem Bildschirmfoto: das groesste zusammenhaengende Feld mit vielen Hell-Dunkel-Wechseln.
 * Noetig, weil der Aztec-Leser den Code nur findet, wenn er das Bild weitgehend fuellt. Ohne Android-Klassen (testbar).
 */
final class Sucher {
    private Sucher() { }

    /** Kasten {x, y, breite, hoehe} um den Code mit etwas Rand, oder null. */
    static int[] kasten(int[] px, int w, int h) {
        int[] zeilen = new int[h];
        for (int y = 0; y < h; y++) zeilen[y] = wechsel(px, y * w, 1, w);
        int[] ys = lauf(zeilen, Math.max(12, w / 60));
        if (ys == null) return null;
        int hh = ys[1] - ys[0] + 1;
        int[] spalten = new int[w];
        for (int x = 0; x < w; x++) spalten[x] = wechsel(px, ys[0] * w + x, w, hh);
        int[] xs = lauf(spalten, Math.max(12, hh / 60));
        if (xs == null) return null;
        int ww = xs[1] - xs[0] + 1;
        if (ww < 60 || hh < 30) return null;
        int rand = Math.max(8, Math.max(ww, hh) / 12);
        int x0 = Math.max(0, xs[0] - rand), y0 = Math.max(0, ys[0] - rand);
        int x1 = Math.min(w - 1, xs[1] + rand), y1 = Math.min(h - 1, ys[1] + rand);
        return new int[]{x0, y0, x1 - x0 + 1, y1 - y0 + 1};
    }

    /** Zahl der Hell-Dunkel-Wechsel entlang einer Linie. */
    private static int wechsel(int[] px, int start, int schritt, int n) {
        int z = 0; boolean vor = dunkel(px[start]);
        for (int i = 1, p = start + schritt; i < n; i++, p += schritt) {
            boolean d = dunkel(px[p]);
            if (d != vor) { z++; vor = d; }
        }
        return z;
    }

    private static boolean dunkel(int c) {
        return ((c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255)) < 1280; // Helligkeit unter 50 %
    }

    /** Laengster Lauf von Linien mit mindestens min Wechseln (kurze Luecken bis 3 Linien zaehlen mit). */
    private static int[] lauf(int[] a, int min) {
        int best0 = -1, best1 = -1, s = -1, luecke = 0;
        for (int i = 0; i <= a.length; i++) {
            boolean ok = i < a.length && a[i] >= min;
            if (ok) { if (s < 0) s = i; luecke = 0; }
            else if (s >= 0 && (i == a.length || ++luecke > 3)) {
                int e = i - luecke - (i == a.length ? 0 : 0);
                if (i == a.length) e = i - 1 - luecke;
                if (e - s > best1 - best0) { best0 = s; best1 = e; }
                s = -1; luecke = 0;
            }
        }
        return best0 < 0 ? null : new int[]{best0, best1};
    }
}
