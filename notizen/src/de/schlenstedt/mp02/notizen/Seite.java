package de.schlenstedt.mp02.notizen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Lesefeld im Punkt-Stil: Text von oben nach unten, hoch/runter blaettert seitenweise,
 * 2 Zeilen der vorigen Seite bleiben stehen. Zeichnet nur bei Aenderungen.
 * Bloecke: Text + Art (0 = hell, 1 = gedimmt); Farben werden beim Zeichnen gelesen.
 */
final class Seite extends View {
    static final int ENDE = -1, ANFANG = -2, BLEIBT = -3;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float k;
    final List<String> bloecke = new ArrayList<>();
    final List<Integer> arten = new ArrayList<>();
    final List<String> zeilen = new ArrayList<>();
    final List<Integer> zArt = new ArrayList<>(), zBlock = new ArrayList<>();
    int oben, breite = -1, anker = ANFANG;
    String fuss = "";

    Seite(Context c) {
        super(c);
        k = Punkt.scale(c);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        p.setTypeface(Punkt.FONT);
    }

    /** Neuer Inhalt; anker = Blocknummer, ab der gezeigt wird, oder ENDE / ANFANG / BLEIBT. */
    void set(List<String> b, List<Integer> a, int anker) {
        bloecke.clear(); bloecke.addAll(b);
        arten.clear(); arten.addAll(a);
        this.anker = anker;
        breite = -1;
        invalidate();
    }

    float zh() { return Punkt.ROW_T * k * 1.25f; }

    int sichtbar() { return Math.max(3, (int) ((getHeight() - 22 * k) / zh())); }

    void umbrechen() {
        breite = getWidth();
        p.setTextSize(Punkt.ROW_T * k);
        zeilen.clear(); zArt.clear(); zBlock.clear();
        for (int i = 0; i < bloecke.size(); i++) {
            int n = zeilen.size();
            wrap(p, bloecke.get(i), breite - Punkt.FOCUS_X - 12 * k, zeilen);
            for (int j = n; j < zeilen.size(); j++) { zArt.add(arten.get(i)); zBlock.add(i); }
        }
        int max = Math.max(0, zeilen.size() - sichtbar());
        if (anker == ENDE) oben = max;
        else if (anker == ANFANG) oben = 0;
        else if (anker >= 0) { oben = zBlock.indexOf(anker); if (oben < 0) oben = max; }
        oben = Math.max(0, Math.min(oben, max));
        anker = BLEIBT;
    }

    static void wrap(Paint p, String s, float w, List<String> out) {
        for (String para : (s == null ? "" : s).split("\n", -1)) {
            if (para.isEmpty()) { out.add(""); continue; }
            while (!para.isEmpty()) {
                int n = p.breakText(para, true, w, null);
                if (n < para.length()) { int sp = para.lastIndexOf(' ', n); if (sp > 0) n = sp + 1; }
                if (n <= 0) n = 1;
                out.add(para.substring(0, n).trim());
                para = para.substring(n);
            }
        }
    }

    /** d = +1 eine Seite weiter, -1 zurueck; false am Rand. */
    boolean blaettern(int d) {
        int max = Math.max(0, zeilen.size() - sichtbar());
        int t = Math.max(0, Math.min(max, oben + d * Math.max(1, sichtbar() - 2)));
        if (t == oben) return false;
        oben = t;
        invalidate();
        return true;
    }

    boolean amEnde() { return oben >= zeilen.size() - sichtbar(); }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        if (getWidth() != breite) umbrechen();
        p.setTextSize(Punkt.ROW_T * k);
        int n = sichtbar();
        for (int i = oben; i < Math.min(zeilen.size(), oben + n); i++) {
            p.setColor(zArt.get(i) == 0 ? Punkt.FG : Punkt.DIM);
            c.drawText(zeilen.get(i), Punkt.FOCUS_X, 6 * k + (i - oben + 1) * zh() - zh() * 0.22f, p);
        }
        if (zeilen.size() > n) { // Lage im Text: duenner Balken rechts
            float h = getHeight() - 22 * k, len = Math.max(8 * k, h * n / zeilen.size());
            float y = (h - len) * oben / Math.max(1, zeilen.size() - n);
            p.setColor(Punkt.FAINT);
            c.drawRect(getWidth() - 4 * k, y, getWidth() - 1, y + len, p);
        }
        if (false && fuss != null) {   // wie bei Punkt: unten steht nichts
            p.setTextSize(14 * k); p.setColor(Punkt.DIM);
            String f = Punkt.fit(p, fuss, getWidth() - 10);
            c.drawText(f, Math.max(5, (getWidth() - p.measureText(f)) / 2), getHeight() - 5 * k, p);
        }
    }
}
