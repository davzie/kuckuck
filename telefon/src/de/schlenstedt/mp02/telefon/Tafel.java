package de.schlenstedt.mp02.telefon;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Bildschirm wie im Punkt-Waehlfeld und Gespraech: oben eine grosse Zeile (Nummer oder Name) mit kleiner Zeile darunter,
 * darunter die Auswahl (gewaehlt 40 px weiss, sonst 24 px gedimmt), ganz unten Zustand und Dauer.
 * sel = -1: die grosse Zeile hat den Fokus (weiss), die Auswahl ist ganz gedimmt.
 */
final class Tafel extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float k;
    String gross = "", klein, zustand, links, rechts, meldung; // links/rechts: unterste Zeile (Name/Zustand und Dauer)
    String leer; // Platzhalter, wenn gross leer ist
    /** Anzeigetext je Auswahlpunkt: die Punkte selbst sind feste (deutsche) Schluessel, gezeigt wird die Uebersetzung. */
    final java.util.Map<String, String> namen = new java.util.HashMap<>();
    String name(String s) { String n = namen.get(s); return n == null ? s : n; }
    final List<String> punkte = new ArrayList<>();
    int sel = -1;
    boolean grossOben = true; // false: Auswahl oben, Zeilen unten (Gespraech)

    Tafel(Context c) { super(c); k = Punkt.scale(c); p.setTypeface(Punkt.FONT); setFocusable(true); setDefaultFocusHighlightEnabled(false); }

    void punkte(List<String> l, int s) { punkte.clear(); punkte.addAll(l); sel = Math.min(s, punkte.size() - 1); invalidate(); }

    /** Auswahl bewegen; von der grossen Zeile (-1) nach unten in die Auswahl und zurueck. */
    boolean bewege(int d, boolean grossWaehlbar) {
        int n = Math.max(grossWaehlbar ? -1 : 0, Math.min(punkte.size() - 1, sel + d));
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

    /** Andere Telefone, Anruf und Gespraech: Zustand klein mit Punkt, Name oder Nummer gross auf der Ankerlinie,
     *  Handlungen darunter (die gewaehlte weiss auf der linken Kante), Dauer und Meldung in der Fusszeile. */
    private void hoch(Canvas c) {
        float w = getWidth(), h = getHeight(), B = Punkt.grund(this, k);
        if (zustand != null) {
            Punkt.zustand(c, p, Punkt.FOCUS_X, B - 60 * k, 15 * k, k);
            text(c, zustand, Punkt.ROW_X, B - 60 * k, 15 * k, Punkt.DIM, w - Punkt.ROW_X - Punkt.FOCUS_X);
        }
        String g = links != null ? links : "";
        float gs = Punkt.FOCUS_T * k, platz = w - 2 * Punkt.FOCUS_X;
        p.setTextSize(gs);
        while (gs > 24 * k && p.measureText(g) > platz) { gs -= 2; p.setTextSize(gs); }
        text(c, g, Punkt.FOCUS_X, B, gs, Punkt.FG, platz);
        float y0 = B + 56 * k, unten = h - 22 * k;
        int passt = Math.max(1, (int) ((unten - 7 * k - y0) / (Punkt.ROW_H * k)) + 1);
        int erste = Math.max(0, Math.min(sel - passt + 1, punkte.size() - passt));
        for (int i = erste; i < punkte.size() && i < erste + passt; i++) {
            boolean f = i == sel;
            text(c, name(punkte.get(i)), f ? Punkt.FOCUS_X : Punkt.ROW_X, y0 + (i - erste) * Punkt.ROW_H * k, Punkt.ROW_T * k, f ? Punkt.FG : Punkt.DIM, w - Punkt.ROW_X - Punkt.FOCUS_X);
        }
        Punkt.fuss(c, this, p, k, meldung != null && !meldung.isEmpty() ? meldung : Punkt.uhrzeit(getContext()), rechts != null ? rechts : Punkt.akku(getContext()));
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        if (!Punkt.MP02 && !grossOben) { hoch(c); return; }
        float w = getWidth(), h = getHeight();
        float fuss = (links != null || rechts != null) ? Punkt.ROW_H * k + 6 * k : 0;
        if (meldung != null && !meldung.isEmpty()) fuss += 20 * k;
        if (zustand != null) fuss += Punkt.ROW_H * k;
        float oben, unten;
        float tiefer = Punkt.tiefer(this, k);   // andere Telefone: auf die Ankerlinie (MP02: 0)
        if (!Punkt.MP02 && grossOben) tiefer += (Punkt.HEAD + Punkt.FOCUS_H * 0.74f - 58) * k;   // grosse Zeile auf die Grundlinie der Auswahl
        c.save(); c.translate(0, tiefer);
        if (grossOben) {
            // grosse Zeile: 56 px, bei langen Nummern kleiner, vorne gekuerzt
            String s = gross.isEmpty() && leer != null ? leer : gross;
            float g = (gross.isEmpty() ? Punkt.ROW_T : Punkt.MP02 ? 56 : Punkt.FOCUS_T) * k;   // andere Telefone: so gross wie jede Auswahl
            p.setTextSize(g);
            float platz = w - 2 * Punkt.FOCUS_X;
            while (g > 28 * k && p.measureText(s) > platz) { g -= 2; p.setTextSize(g); }
            if (p.measureText(s) > platz) { // lange Nummern: vorne kuerzen, das Ende bleibt sichtbar
                while (s.length() > 1 && p.measureText("…" + s) > platz) s = s.substring(1);
                s = "…" + s;
            }
            p.setColor(sel < 0 && !gross.isEmpty() ? Punkt.FG : Punkt.DIM);
            c.drawText(s, Punkt.FOCUS_X, 58 * k, p);
            float y = 58 * k;
            if (klein != null && !klein.isEmpty()) { y += 28 * k; text(c, klein, Punkt.ROW_X, y, Punkt.ROW_T * k, Punkt.DIM, w - Punkt.ROW_X - 6); }
            oben = y + 10 * k; unten = h - fuss - tiefer;
        } else { oben = 0; unten = h - fuss - tiefer; }
        // Auswahl
        c.save();
        c.clipRect(0, oben, w, unten);
        int s0 = Math.max(sel, 0);
        float anker = grossOben ? oben + (sel < 0 ? 0 : (sel > 0 ? Punkt.ROW_H * k : 0))
            : Punkt.MP02 ? oben + Math.min(Punkt.HEAD * k * 0.6f, (unten - oben - Punkt.FOCUS_H * k) / 2) : Punkt.HEAD * k;
        for (int i = 0; i < punkte.size(); i++) {
            float y;
            if (sel >= 0 && i == sel) {
                text(c, name(punkte.get(i)), Punkt.FOCUS_X, anker + Punkt.FOCUS_H * k * 0.74f, Punkt.FOCUS_T * k, Punkt.FG, w - Punkt.FOCUS_X - 6);
                continue;
            }
            if (sel < 0) y = anker + i * Punkt.ROW_H * k + Punkt.ROW_H * k * 0.78f;
            else if (i < s0) y = anker - (s0 - i) * Punkt.ROW_H * k + Punkt.ROW_H * k * 0.72f;
            else y = anker + Punkt.FOCUS_H * k + (i - s0 - 1) * Punkt.ROW_H * k + Punkt.ROW_H * k * 0.78f;
            if (y - Punkt.ROW_T * k * 0.75f < oben || y + 7 * k > unten) continue; // halb abgeschnittene Zeilen oben/unten weglassen (wie Punkt.Liste)
            text(c, name(punkte.get(i)), Punkt.ROW_X, y, Punkt.ROW_T * k, Punkt.DIM, w - Punkt.ROW_X - 6);
        }
        c.restore();
        c.restore();   // Ende der Verschiebung; die Fusszeilen stehen am unteren Rand
        // Fusszeilen: Zustand/Name links, Dauer rechts; darunter eine kurze Meldung
        float y = h - (meldung != null && !meldung.isEmpty() ? 26 * k : 8 * k);
        if (rechts != null) {
            p.setTextSize(Punkt.ROW_T * k);
            float rw = p.measureText(rechts);
            text(c, rechts, w - rw - Punkt.FOCUS_X, y, Punkt.ROW_T * k, Punkt.FG, rw + 1);
            if (links != null) text(c, links, Punkt.FOCUS_X, y, Punkt.ROW_T * k, Punkt.FG, w - rw - 3 * Punkt.FOCUS_X - 8);
        } else if (links != null) text(c, links, Punkt.FOCUS_X, y, Punkt.ROW_T * k, Punkt.FG, w - 2 * Punkt.FOCUS_X);
        if (zustand != null) text(c, zustand, Punkt.FOCUS_X, y - Punkt.ROW_H * k, Punkt.ROW_T * k, Punkt.DIM, w - 2 * Punkt.FOCUS_X);
        if (!Punkt.MP02 && links == null && rechts == null && (meldung == null || meldung.isEmpty())) Punkt.fuss(c, this, p, k, Punkt.uhrzeit(getContext()), Punkt.akku(getContext()));
        if (meldung != null && !meldung.isEmpty()) {
            p.setTextSize(14 * k);
            float mw = p.measureText(meldung);
            text(c, meldung, Math.max(5, (w - mw) / 2), h - 5 * k, 14 * k, Punkt.DIM, w - 10);
        }
    }
}
