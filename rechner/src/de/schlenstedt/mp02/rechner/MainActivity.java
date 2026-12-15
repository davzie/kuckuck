package de.schlenstedt.mp02.rechner;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormatSymbols;

/**
 * Rechner im Punkt-Stil. Die Zahl steht gross auf der Ankerlinie, darueber klein die laufende Rechnung,
 * darunter die Rechenarten als Liste.
 * Tasten: Ziffern tippen · * = Komma · # = Vorzeichen · hoch/runter waehlt die Rechenart · Punkt-Taste wendet sie an ·
 * Zurueck loescht eine Ziffer, bei leerer Zahl die Rechnung, dann schliesst der Rechner.
 */
public class MainActivity extends Activity {
    static final String[] ART = {"+", "−", "×", "÷", "="};
    String ein = "";          // getippte Zahl, mit "." als Komma und "-" als Vorzeichen
    BigDecimal acc;           // Zwischenergebnis
    String op;                // gemerkte Rechenart
    boolean frisch, fehler;   // frisch: ein ist ein Ergebnis, die naechste Ziffer beginnt neu
    int sel;
    Anzeige anzeige;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        anzeige = new Anzeige(this);
        setContentView(anzeige);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); anzeige.invalidate(); }

    String[] namen() {
        return Punkt.de() ? new String[]{"Plus", "Minus", "Mal", "Geteilt", "Ergebnis"} : new String[]{"Plus", "Minus", "Times", "Divided by", "Result"};
    }

    static BigDecimal rechne(BigDecimal a, String o, BigDecimal b) {
        switch (o) {
            case "+": return a.add(b);
            case "−": return a.subtract(b);
            case "×": return a.multiply(b);
            default: return b.signum() == 0 ? null : a.divide(b, 10, RoundingMode.HALF_UP);
        }
    }

    static String roh(BigDecimal x) {
        x = x.setScale(Math.min(Math.max(x.scale(), 0), 10), RoundingMode.HALF_UP).stripTrailingZeros();
        if (x.scale() < 0) x = x.setScale(0);
        return x.toPlainString();
    }

    /** Fuer die Anzeige: Komma der Sprache, echtes Minuszeichen. */
    static String schoen(String s) {
        if (s.isEmpty()) return "0";
        return s.replace('.', DecimalFormatSymbols.getInstance().getDecimalSeparator()).replace("-", "−");
    }

    void anwenden(String neu) {
        fehler = false;
        BigDecimal cur = ein.isEmpty() || ein.equals("-") ? null : new BigDecimal(ein);
        if (acc != null && op != null && cur != null) {
            BigDecimal r = rechne(acc, op, cur);
            if (r == null) { fehler = true; acc = null; op = null; ein = ""; frisch = false; return; }
            acc = r;
        } else if (cur != null) acc = cur;
        if (neu.equals("=")) {
            if (acc != null) ein = roh(acc);
            acc = null; op = null; frisch = true;
        } else if (acc != null) { op = neu; ein = ""; frisch = false; }
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) {
            if (frisch) { ein = ""; frisch = false; }
            fehler = false;
            if (ein.replace("-", "").replace(".", "").length() < 12) ein = (ein.equals("0") ? "" : ein.equals("-0") ? "-" : ein) + (char) ('0' + c - KeyEvent.KEYCODE_0);
            anzeige.invalidate(); return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_STAR:
                if (frisch) { ein = ""; frisch = false; }
                if (!ein.contains(".")) ein = (ein.isEmpty() || ein.equals("-") ? ein + "0" : ein) + ".";
                anzeige.invalidate(); return true;
            case KeyEvent.KEYCODE_POUND:
                frisch = false;
                ein = ein.startsWith("-") ? ein.substring(1) : "-" + ein;
                anzeige.invalidate(); return true;
            case KeyEvent.KEYCODE_DPAD_UP: sel = Math.max(0, sel - 1); anzeige.invalidate(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: sel = Math.min(ART.length - 1, sel + 1); anzeige.invalidate(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                anwenden(ART[sel]);
                if (!ART[sel].equals("=")) sel = ART.length - 1;   // nach einer Rechenart liegt „Ergebnis“ am naechsten
                else sel = 0;
                anzeige.invalidate(); return true;
            case KeyEvent.KEYCODE_BACK:
                if (!ein.isEmpty() && !frisch) { ein = ein.substring(0, ein.length() - 1); anzeige.invalidate(); return true; }
                if (!ein.isEmpty() || acc != null || op != null || fehler) { ein = ""; acc = null; op = null; frisch = false; fehler = false; sel = 0; anzeige.invalidate(); return true; }
                finish(); return true;
        }
        return super.onKeyDown(c, e);
    }

    final class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;

        Anzeige(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            float w = getWidth(), h = getHeight(), B = Punkt.grund(this, k);
            // laufende Rechnung, klein
            String oben = fehler ? (Punkt.de() ? "Durch null geht nicht" : "Cannot divide by zero") : acc != null && op != null ? schoen(roh(acc)) + " " + op : "";
            if (!oben.isEmpty()) Punkt.zustandszeile(c, this, p, k, oben, false);
            // die Zahl, gross; lange Zahlen werden kleiner
            String z = schoen(ein);
            float g = Punkt.FOCUS_T * k, platz = w - 2 * Punkt.FOCUS_X;
            p.setTextSize(g);
            while (g > 20 * k && p.measureText(z) > platz) { g -= 2; p.setTextSize(g); }
            p.setColor(ein.isEmpty() ? Punkt.DIM : Punkt.FG);
            c.drawText(z, Punkt.FOCUS_X, B, p);
            // Rechenarten: die gewaehlte weiss auf der linken Kante
            String[] n = namen();
            float y0 = B + 56 * k, unten = h - (Punkt.MP02 ? 0 : 22 * k);
            int passt = Math.max(1, (int) ((unten - 7 * k - y0) / (Punkt.ROW_H * k)) + 1);
            int erste = Math.max(0, Math.min(sel - passt + 1, n.length - passt));
            p.setTextSize(Punkt.ROW_T * k);
            for (int i = erste; i < n.length && i < erste + passt; i++) {
                boolean f = i == sel;
                p.setColor(f ? Punkt.FG : Punkt.DIM);
                c.drawText(n[i], f ? Punkt.FOCUS_X : Punkt.ROW_X, y0 + (i - erste) * Punkt.ROW_H * k, p);
            }
            if (!Punkt.MP02) Punkt.fuss(c, this, p, k, Punkt.uhrzeit(getContext()), Punkt.akku(getContext()));
        }
    }
}
