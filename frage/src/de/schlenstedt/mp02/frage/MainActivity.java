package de.schlenstedt.mp02.frage;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Netz;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/**
 * Claude als Hilfe „wenn man nicht weiterkommt“: Frage tippen, Punkt senden, Antwort lesen (hoch/runter blaettert).
 * Laeuft ueber einen eigenen Server (server/api.php, Adresse in /sdcard/MP02/server.txt); kann auch Eintraege auf
 * die Listen setzen („Milch auf die Einkaufsliste“).
 * # = neue Frage.
 */
public class MainActivity extends Activity {
    SharedPreferences store;
    Eingabe eingabe;
    Antwort antwort;
    volatile boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this); // liest die Farbe neu (frage hat keine Punkt.Liste, die das sonst tut)
        Netz.token(this);    // Zugangsschluessel gleich beim Start aus Download uebernehmen (Datei liegt dort nur kurz)
        store = getSharedPreferences("frage", MODE_PRIVATE);
        eingabe = new Eingabe(this, getString(R.string.ask_hint));
        eingabe.setOnEditorActionListener((v, a, e) -> { senden(); return true; });
        antwort = new Antwort(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(Punkt.ROW_X - 4, 8, 16, 0);
        box.addView(eingabe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(antwort, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        antwort.set(store.getString("q", ""), store.getString("a", ""));
        if (store.getString("a", "").isEmpty()) eingabe.requestFocus(); else { eingabe.setVisibility(View.GONE); antwort.requestFocus(); }
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); antwort.invalidate(); }

    void senden() {
        final String q = eingabe.getText().toString().trim();
        if (q.isEmpty() || busy) return;
        busy = true;
        eingabe.hideKeyboard();
        eingabe.setText("");
        eingabe.setVisibility(View.GONE);
        antwort.requestFocus();
        antwort.set(q, getString(R.string.thinking));
        new Thread(() -> {
            String a;
            try { a = new JSONObject(Netz.call(this, null, "a", "frage", "q", q)).optString("antwort", getString(R.string.no_answer)); }
            catch (Exception e) { a = e.getMessage() != null && e.getMessage().equals(getString(R.string.common_no_server)) ? e.getMessage() : getString(e.getMessage() != null && e.getMessage().startsWith(getString(R.string.common_no_access)) ? R.string.no_connection_no_access : R.string.common_no_connection); }
            final String r = a;
            store.edit().putString("q", q).putString("a", r).apply();
            runOnUiThread(() -> { busy = false; antwort.set(q, r); });
        }).start();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (eingabe.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) { senden(); return true; }
            if (k == KeyEvent.KEYCODE_BACK && !antwort.empty()) { eingabe.hideKeyboard(); eingabe.setVisibility(View.GONE); antwort.requestFocus(); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: antwort.scroll(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: antwort.scroll(1); return true;
            case KeyEvent.KEYCODE_POUND: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                eingabe.setVisibility(View.VISIBLE);
                eingabe.requestFocus();
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    /** Frage klein und grau, Antwort in Lesegroesse, umbrochen; hoch/runter blaettert zeilenweise. */
    final class Antwort extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k = Punkt.scale(getContext());
        String q = "", a = "";
        List<String> lines = new ArrayList<>();
        int top;

        Antwort(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        boolean empty() { return a.isEmpty(); }

        void set(String q, String a) { this.q = q; this.a = a; top = 0; lines.clear(); invalidate(); }

        void scroll(int d) { top = Math.max(0, Math.min(Math.max(0, lines.size() - 3), top + d)); invalidate(); }

        void wrap(float w) {
            lines.clear();
            p.setTextSize(22 * k);
            for (String para : a.split("\n")) {
                String rest = para.trim();
                while (!rest.isEmpty()) {
                    int n = p.breakText(rest, true, w, null);
                    if (n < rest.length()) { int sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp; }
                    lines.add(rest.substring(0, n).trim());
                    rest = rest.substring(n).trim();
                }
            }
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            float w = getWidth() - Punkt.FOCUS_X - 8;
            if (lines.isEmpty() && !a.isEmpty()) wrap(w);
            p.setTextSize(16 * k); p.setColor(Punkt.DIM);
            if (!q.isEmpty()) c.drawText(Punkt.fit(p, q, getWidth() - Punkt.ROW_X - 6), Punkt.ROW_X, 22 * k, p);
            p.setTextSize(22 * k); p.setColor(Punkt.FG);
            float y = 52 * k, lh = 28 * k;
            for (int i = top; i < lines.size() && y < getHeight() - 4; i++, y += lh) c.drawText(lines.get(i), Punkt.FOCUS_X + 3, y, p);
            if (a.isEmpty()) { p.setColor(Punkt.DIM); c.drawText(getString(R.string.type_question), Punkt.ROW_X, 52 * k, p); }
        }
    }
}
