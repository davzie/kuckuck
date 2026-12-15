package de.schlenstedt.mp02.telefon;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Waehlfeld und Anruf, nach Punkts Telefon gebaut (dort ausgemessen und im Simulator daneben gelegt, siehe ABGLEICH.md).
 *
 * Waehlfeld: Nummer 40 gross auf Grundlinie 72, darunter die Handlungen als graue Zeilen (ab 107, Schritt 33).
 *   Mit „runter“ wird die Nummer zur grauen Zeile und die gewaehlte Handlung steht gross auf Grundlinie 116.
 * Anruf: Zustandszeile (Pfeil, „Eingehender Anruf“, rechts die Dauer) auf Grundlinie 72, Name oder Nummer gross auf 116,
 *   Handlungen grau darunter. Nach „runter“: oben eine schmale Zeile mit Name und Dauer, die gewaehlte Handlung gross.
 * Keine Fusszeilen, keine Kleinschrift.
 */
final class Tafel extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float k;
    String gross = "", klein, zustand, links, rechts, meldung; // Anruf: links = Name/Nummer, rechts = Dauer, meldung ersetzt kurz den Zustand
    String leer; // Platzhalter, wenn gross leer ist
    int pfeil;   // Anruf: 1 = eingehend, 2 = ausgehend, 0 = keiner
    /** Anzeigetext je Auswahlpunkt: die Punkte selbst sind feste (deutsche) Schluessel, gezeigt wird die Uebersetzung. */
    final java.util.Map<String, String> namen = new java.util.HashMap<>();
    String name(String s) { String n = namen.get(s); return n == null ? s : n; }
    final List<String> punkte = new ArrayList<>();
    int sel = -1;
    boolean grossOben = true; // true: Waehlfeld · false: Anruf
    private boolean bewegt;   // Anruf: erst nach „runter/hoch“ steht eine Handlung gross

    static final float ZUSTAND = 72, FOKUS = 116, DRUEBER = 63, DRUNTER = 152, SCHRITT = 33;

    Tafel(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT); setFocusable(true); setDefaultFocusHighlightEnabled(false); }

    void punkte(List<String> l, int s) {
        if (!punkte.equals(l)) bewegt = false;
        punkte.clear(); punkte.addAll(l); sel = Math.min(s, punkte.size() - 1); invalidate();
    }

    /** Auswahl bewegen; von der grossen Zeile (-1) nach unten in die Auswahl und zurueck. */
    boolean bewege(int d, boolean grossWaehlbar) {
        int n = Math.max(grossWaehlbar ? -1 : 0, Math.min(punkte.size() - 1, sel + d));
        if (!grossOben && !bewegt) {   // Anruf: der erste Druck nach unten oeffnet die Handlungen auf der ersten
            if (d < 0 || punkte.isEmpty()) return false;
            bewegt = true; sel = Math.max(sel, 0); invalidate(); return true;
        }
        if (!grossOben && d < 0 && sel == 0) { bewegt = false; invalidate(); return true; }   // zurueck zum Namen
        if (n == sel) return false;
        sel = n; invalidate(); return true;
    }
    String gewaehlt() { return sel >= 0 && sel < punkte.size() ? punkte.get(sel) : null; }

    private float text(Canvas c, String s, float x, float y, float size, int farbe, float breite) {
        p.setTextSize(size); p.setColor(farbe);
        s = Punkt.fit(p, s, breite);
        c.drawText(s, x, y, p);
        return p.measureText(s);
    }

    /** Grosse Zeile: 40, bei Platzmangel kleiner; lange Nummern vorne gekuerzt, das Ende bleibt sichtbar. */
    private void grosseZeile(Canvas c, String s, float y, int farbe, boolean nummer) {
        float g = Punkt.FOCUS_T * k, platz = getWidth() - 2 * Punkt.FOCUS_X;
        p.setTextSize(g);
        while (g > 28 * k && p.measureText(s) > platz) { g -= 2; p.setTextSize(g); }
        if (nummer && p.measureText(s) > platz) {
            while (s.length() > 1 && p.measureText("…" + s) > platz) s = s.substring(1);
            s = "…" + s;
        }
        text(c, s, Punkt.FOCUS_X, y, g, farbe, platz);
    }

    private void zeile(Canvas c, String s, float y) {
        if (y - Punkt.ROW_T * k > getHeight() || y < 0) return;
        text(c, s, Punkt.ROW_X, y, Punkt.ROW_T * k, Punkt.DIM, getWidth() - Punkt.ROW_X - 6);
    }

    /** Liste um die grosse Zeile auf Grundlinie FOKUS: zeilen[f] gross, die anderen grau darueber und darunter. */
    private void liste(Canvas c, List<String> zeilen, int f, float obenFrei) {
        for (int i = 0; i < zeilen.size(); i++) {
            if (i == f) { grosseZeile(c, zeilen.get(i), FOKUS * k, Punkt.FG, false); continue; }
            float y = i < f ? (DRUEBER - (f - i - 1) * SCHRITT) * k : (DRUNTER + (i - f - 1) * SCHRITT) * k;
            if (i < f && y - Punkt.ROW_T * k < obenFrei * k) continue;
            zeile(c, zeilen.get(i), y);
        }
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        float w = getWidth();
        c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: derselbe Aufbau, auf der Ankerlinie (MP02: 0)
        List<String> z = new ArrayList<>();
        if (grossOben) {
            // ---------- Waehlfeld ----------
            if (sel < 0) {
                if (gross.isEmpty()) { if (leer != null) text(c, leer, Punkt.ROW_X, ZUSTAND * k, Punkt.ROW_T * k, Punkt.DIM, w - Punkt.ROW_X - 6); }
                else grosseZeile(c, gross, ZUSTAND * k, Punkt.FG, true);
                if (klein != null && !klein.isEmpty()) zeile(c, klein, 34 * k);
                for (int i = 0; i < punkte.size(); i++) zeile(c, name(punkte.get(i)), (107 + i * SCHRITT) * k);
                return;
            }
            if (!gross.isEmpty()) z.add(gross);
            for (String s : punkte) z.add(name(s));
            liste(c, z, sel + (gross.isEmpty() ? 0 : 1), 0);
            return;
        }
        // ---------- Anruf ----------
        String wer = links != null ? links : "";
        boolean menue = bewegt && sel >= 0 && !punkte.isEmpty();
        float rw = 0;
        if (rechts != null) { p.setTextSize(Punkt.ROW_T * k); rw = p.measureText(rechts); }
        if (!menue) {
            String zs = meldung != null && !meldung.isEmpty() ? meldung : zustand;
            float x = Punkt.FOCUS_X;
            if (pfeil != 0) { p.setColor(Punkt.FG); Punkt.pfeil(c, p, x + 2 * k, ZUSTAND * k - 2 * k, 14 * k, k, pfeil); x = Punkt.ROW_X; }
            if (rechts != null) text(c, rechts, w - rw - 4 * k, ZUSTAND * k, Punkt.ROW_T * k, Punkt.FG, rw + 1);
            if (zs != null) text(c, zs, x, ZUSTAND * k, Punkt.ROW_T * k, Punkt.FG, w - x - rw - 12 * k);
            grosseZeile(c, wer, FOKUS * k, Punkt.FG, true);
            for (int i = 0; i < punkte.size(); i++) zeile(c, name(punkte.get(i)), (DRUNTER + i * SCHRITT) * k);
            return;
        }
        // Handlungen gewaehlt: oben schmal Name und Dauer, die Handlung gross
        float x = Punkt.ROW_X;
        if (pfeil != 0) { p.setColor(Punkt.DIM); Punkt.pfeil(c, p, Punkt.FOCUS_X + 2 * k, 24 * k, 14 * k, k, pfeil); }
        if (rechts != null) text(c, rechts, w - rw - 5 * k, 26 * k, Punkt.ROW_T * k, Punkt.DIM, rw + 1);
        text(c, wer, x, 26 * k, Punkt.ROW_T * k, Punkt.DIM, w - x - rw - 12 * k);
        for (String s : punkte) z.add(name(s));
        liste(c, z, sel, 30);
    }
}
