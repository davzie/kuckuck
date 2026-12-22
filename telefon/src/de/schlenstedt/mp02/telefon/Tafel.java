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
    String gross = "", klein, zustand, links, rechts, meldung, zweit; // Anruf: links = Name/Nummer, rechts = Dauer, meldung ersetzt kurz den Zustand
    String leer; // Platzhalter, wenn gross leer ist
    int pfeil;   // Anruf: 1 = eingehend, 2 = ausgehend, 0 = keiner
    /** Anzeigetext je Auswahlpunkt: die Punkte selbst sind feste (deutsche) Schluessel, gezeigt wird die Uebersetzung. */
    final java.util.Map<String, String> namen = new java.util.HashMap<>();
    String name(String s) { String n = namen.get(s); return n == null ? s : n; }
    final List<String> punkte = new ArrayList<>();
    int sel = -1;
    int marke = -1; // Waehlfeld: Schreibmarke in der Nummer (-1 = keine)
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
        if (!grossOben) {   // Anruf wie auf Punkts Fotos: unten steht eine Handlung, hoch/runter blaettert im Kreis
            if (punkte.isEmpty()) return false;
            sel = ((Math.max(sel, 0) + d) % punkte.size() + punkte.size()) % punkte.size(); invalidate(); return true;
        }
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
        if (nummer && marke >= 0 && marke <= s.length() && !s.startsWith("…") && grossOben && sel < 0) { // wie Punkt: blinkende Schreibmarke
            if ((android.os.SystemClock.uptimeMillis() / 500) % 2 == 0) {
                float x = Punkt.FOCUS_X + p.measureText(s, 0, marke) + 1 * k;
                p.setColor(farbe); c.drawRect(x, y - 30 * k, x + 1.5f * k, y + 4 * k, p);
            }
            postInvalidateDelayed(500);
        }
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

    /** Punkts Lautstaerke-Bildschirm im Gespraech (SimDialer volume_layout): >= 0 zeigt diese Zahl. */
    int laut = -1;

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        float w = getWidth();
        if (laut >= 0) {
            // wie Punkt: oben und unten ein 24 hoher grauer Verlauf (#1e1e1e), dazwischen die Zahl 77 gross, mittig
            c.translate(0, Punkt.tiefer(this, k));
            android.graphics.Paint g = new android.graphics.Paint();
            g.setShader(new android.graphics.LinearGradient(0, 0, 0, 24 * k, 0xff1e1e1e, 0x001e1e1e, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, 24 * k, g);
            g.setShader(new android.graphics.LinearGradient(0, 216 * k, 0, 240 * k, 0x001e1e1e, 0xff1e1e1e, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 216 * k, w, 240 * k, g);
            p.setColor(Punkt.FG); p.setTextSize(77 * k);
            String s = String.valueOf(laut);
            c.drawText(s, (w - p.measureText(s)) / 2, (24 + 29) * k - p.ascent(), p);
            return;
        }
        c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: derselbe Aufbau, auf der Ankerlinie (MP02: 0)
        List<String> z = new ArrayList<>();
        if (grossOben) {
            // ---------- Waehlfeld ----------
            if (sel < 0) {
                if (gross.isEmpty()) {   // wie Punkt: leeres Feld zeigt nur die Schreibmarke, keinen Hinweis
                    if ((android.os.SystemClock.uptimeMillis() / 500) % 2 == 0) { p.setColor(Punkt.FG); c.drawRect(Punkt.FOCUS_X * k + 2 * k, ZUSTAND * k - 30 * k, Punkt.FOCUS_X * k + 3.5f * k, ZUSTAND * k + 4 * k, p); }
                    postInvalidateDelayed(500);
                }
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
        boolean menue = false;   // Punkts Fotos: keine Liste, nur eine Handlung unten
        float rw = 0;
        if (rechts != null) { p.setTextSize(Punkt.ROW_T * k); rw = p.measureText(rechts); }
        if (!menue) {
            String zs = meldung != null && !meldung.isEmpty() ? meldung : zustand;
            float x = Punkt.FOCUS_X;
            if (pfeil != 0) { p.setColor(Punkt.FG); Punkt.pfeil(c, p, x + 2 * k, ZUSTAND * k - 2 * k, 14 * k, k, pfeil); x = Punkt.ROW_X; }
            if (rechts != null) text(c, rechts, w - rw - 4 * k, ZUSTAND * k, Punkt.ROW_T * k, Punkt.FG, rw + 1);
            if (zs != null) text(c, zs, x, ZUSTAND * k, Punkt.ROW_T * k, Punkt.FG, w - x - rw - 12 * k);
            grosseZeile(c, wer, FOKUS * k, Punkt.FG, !wer.matches(".*\\p{L}.*"));   // Nummern vorn kuerzen, Namen hinten
            if (zweit != null) text(c, zweit, Punkt.ROW_X * k, DRUNTER * k, Punkt.ROW_T * k, Punkt.DIM, w - (Punkt.ROW_X + 5) * k);   // der andere Anruf
            String h = gewaehlt();
            if (h != null) text(c, name(h), Punkt.FOCUS_X * k, 224 * k, Punkt.ROW_T * k, Punkt.DIM, w - 2 * Punkt.FOCUS_X * k);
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
