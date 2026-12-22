package de.schlenstedt.mp02.nachrichten;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.PathInterpolator;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Gespraechsliste wie im Punkt-Original (ConversationListMain): Punkt-Menue-Zeilen, rechts ein runder Zaehler
 * fuer Ungelesenes und „D“ fuer einen Entwurf, sonst Uhrzeit, Wochentag oder Datum; unter der gewaehlten Zeile Datum und letzte Nachricht.
 * Nach den festen Eintraegen (Vorlagen, Neue Nachricht) eine Trennlinie.
 */
final class Zeilen extends View {
    static final class Z {
        final String text, sub; final int neu; final boolean entwurf; final Object tag;
        /** Rechts, solange weder Entwurf noch Ungelesenes dort steht. */
        final String datum;
        Z(String text, String sub, int neu, boolean entwurf, Object tag) { this(text, sub, neu, entwurf, tag, null); }
        Z(String text, String sub, int neu, boolean entwurf, Object tag, String datum) { this.datum = datum; this.text = text; this.sub = sub; this.neu = neu; this.entwurf = entwurf; this.tag = tag; }
    }

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final List<Z> z = new ArrayList<>();
    final float k;
    int sel, trenner = -1;
    float shift;
    ValueAnimator anim;

    Zeilen(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

    void set(List<Z> l, int s, int trenner) {
        z.clear(); z.addAll(l);
        this.trenner = trenner;
        sel = Math.max(0, Math.min(s, z.size() - 1));
        invalidate();
    }

    Z current() { return sel < z.size() ? z.get(sel) : null; }

    boolean move(int d) {
        int n = Math.max(0, Math.min(z.size() - 1, sel + d));
        if (n == sel) return false;
        sel = n;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(d > 0 ? 1f : -1f, 0f);
        anim.setDuration(300);
        anim.setInterpolator(new PathInterpolator(0f, 0f, 0.2f, 1f));
        anim.addUpdateListener(a -> { shift = (float) a.getAnimatedValue(); invalidate(); });
        anim.start();
        return true;
    }

    /** Rechte Marken (Zaehler, D), sonst das Datum auf der Grundlinie y zeichnen; gibt die belegte Breite zurueck. */
    float marken(Canvas c, Z it, float yMitte, float y, float d, boolean fokus) {
        if (it.datum != null && it.neu == 0 && !it.entwurf) {
            p.setTextSize(Punkt.ROW_T * k); p.setColor(fokus ? Punkt.FG : Punkt.DIM);
            float b = p.measureText(it.datum) + 7 * k;
            c.drawText(it.datum, getWidth() - b, y, p);
            return b + 7 * k;
        }
        float x = getWidth() - 7 * k, r = d / 2;
        p.setTextSize((fokus ? 24 : 16) * k);
        if (it.entwurf) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * k); p.setColor(fokus ? Punkt.FG : Punkt.DIM);
            c.drawCircle(x - r, yMitte, r - k, p);
            p.setStyle(Paint.Style.FILL);
            c.drawText("D", x - r - p.measureText("D") / 2, yMitte + p.getTextSize() * 0.36f, p);
            x -= d + 7 * k;
        }
        if (it.neu > 0) {   // andere Telefone: Anzahl im Kreis als Umriss, wie auf Punkts eigenen Bildern
            String n = it.neu > 99 ? "99" : String.valueOf(it.neu);
            x -= Punkt.FOCUS_X;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * k); p.setColor(fokus ? Punkt.FG : Punkt.DIM);
            c.drawCircle(x - r, yMitte, r - k, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextSize((fokus ? 20 : 14) * k);
            c.drawText(n, x - r - p.measureText(n) / 2, yMitte + p.getTextSize() * 0.36f, p);
            x -= d + 7 * k;
        } else if (it.neu > 0) {
            String n = it.neu > 99 ? "99" : String.valueOf(it.neu);
            p.setColor(fokus ? Punkt.FG : Punkt.DIM);
            c.drawCircle(x - r, yMitte, r, p);
            p.setColor(Punkt.BG);
            c.drawText(n, x - r - p.measureText(n) / 2, yMitte + p.getTextSize() * 0.36f, p);
            x -= d + 7 * k;
        }
        return getWidth() - x;
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Punkt.BG);
        float w = getWidth(), top = Punkt.kopf(getHeight() / k) * k + shift * Punkt.ROW_H * k;
        Z cur = current();
        float subExtra = 0;   // wie bei Punkt: keine Vorschauzeile unter dem Namen
        boolean hoch = false;   // andere Telefone: Fusszeile mit Uhrzeit und Akku, Zeilen enden darueber
        c.save();
        if (hoch) c.clipRect(0, 0, w, getHeight() - 22 * k);
        for (int i = 0; i < z.size(); i++) {
            Z it = z.get(i);
            float y, rand;
            if (i == sel) {
                y = top + Punkt.FOCUS_H * k * 0.74f;
                rand = marken(c, it, y - 14 * k, y, 32 * k, true);
                p.setTextSize(Punkt.FOCUS_T * k); p.setColor(Punkt.FG);
                c.drawText(Punkt.fit(p, it.text, w - Punkt.FOCUS_X - rand - 6), Punkt.FOCUS_X, y, p);
                if (subExtra > 0) {
                    p.setTextSize(Punkt.ROW_T * 0.8f * k); p.setColor(Punkt.DIM);
                    c.drawText(Punkt.fit(p, it.sub, w - Punkt.ROW_X - 6), Punkt.ROW_X, y + 24 * k, p);
                }
            } else {
                if (i < sel) y = top - (sel - i) * Punkt.ROW_H * k + Punkt.ROW_H * k * 0.72f;
                else y = top + Punkt.FOCUS_H * k + subExtra + (i - sel - 1) * Punkt.ROW_H * k + Punkt.ROW_H * k * 0.78f;
                if (y < -Punkt.ROW_H * k || y - 7 * k > getHeight()) continue;
                if (hoch && y + 7 * k > getHeight() - 22 * k) continue;
                rand = marken(c, it, y - 8 * k, y, 24 * k, false);
                p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
                c.drawText(Punkt.fit(p, it.text, w - Punkt.ROW_X - rand - 6), Punkt.ROW_X, y, p);
            }
            if (i == trenner && i != sel) { // duenne Linie ueber dem ersten Gespraech
                p.setColor(Punkt.FAINT);
                float ly = (i < sel ? y - Punkt.ROW_H * k * 0.72f : y - Punkt.ROW_H * k * 0.78f) + 1;
                c.drawRect(Punkt.ROW_X, ly, w - Punkt.ROW_X * k, ly + Math.max(1, k), p); // wie Punkt: Linie endet mit Rand
            }
        }
        c.restore();
        if (hoch) Punkt.fuss(c, this, p, k, Punkt.uhrzeit(getContext()), Punkt.akku(getContext()));
    }
}
