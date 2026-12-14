package ch.punkt.mp02.calendar;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Punkt;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Kalender im Stil der Punkt-Originalapp: Monatsraster mit Kalenderwochen, dazu Tagesansicht mit Terminen.
 * Tasten: Pfeil hoch/runter = Tag, 2/8 = Woche, 1/3 = Monat, 0 = heute, Punkt = Tag oeffnen, * = abgleichen.
 */
public class MainActivity extends Activity {
    // Farben nicht kopieren, sondern beim Zeichnen aus Punkt lesen: der Helfer kann sie umschalten
    private static final long SYNC_AGE = 30 * 60000L;

    private Typeface font;
    private float k = 1f; // Schriftgroesse aus den Systemeinstellungen, wie in allen eigenen Apps
    private Calendar sel;
    private List<Ev> events = new ArrayList<>();
    private MonthView month;
    private DayView day;
    private View setup;
    private int mode; // 0 Monat, 1 Tag, 2 Einrichtung
    private volatile boolean syncing;
    private String status = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        font = Typeface.DEFAULT; // Systemschrift wie alle Punkt-Apps (einheitliches Bild, keine eigene Schriftdatei laden)
        sel = today();
        month = new MonthView(this);
        day = new DayView(this);
        events = Sync.load(this);
        Erinnerung.plan(this, events);
        Erinnerung.job(this);
        // fuer /sdcard/MP02/heute.txt („Guten Morgen“ im Wecker); ohne die Erlaubnis wird nur nichts geteilt
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        show(Sync.hasLogin(this) ? 0 : 2);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this); // Farbe kann im Helfer geaendert worden sein
        if (setup != null) setup.setBackgroundColor(Punkt.BG);
        refresh();
        long last = Sync.prefs(this).getLong("last", 0);
        if (Sync.hasLogin(this) && System.currentTimeMillis() - last > SYNC_AGE) sync(false);
    }

    static Calendar today() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private void show(int m) {
        mode = m;
        if (m == 0) setContentView(month);
        else if (m == 1) { day.open(); setContentView(day); }
        else setContentView(setup = buildSetup());
    }

    private boolean online() {
        NetworkInfo n = ((ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private void sync(final boolean manual) {
        if (syncing) return;
        if (!online()) { if (manual) { status = getString(R.string.common_no_connection); refresh(); } return; }
        syncing = true;
        status = getString(R.string.syncing);
        refresh();
        new Thread(new Runnable() {
            @Override public void run() {
                final String err = Sync.run(MainActivity.this);
                final List<Ev> fresh = Sync.load(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        syncing = false;
                        events = fresh;
                        status = err == null ? "" : err;
                        if (err != null && err.equals(getString(R.string.wrong_password))) show(2); else refresh();
                    }
                });
            }
        }).start();
    }

    private void refresh() {
        if (mode == 0) month.invalidate(); else if (mode == 1) day.invalidate();
    }

    /** Termine, die den Tag d beruehren. */
    List<Ev> on(Calendar d) {
        long s = d.getTimeInMillis();
        Calendar n = (Calendar) d.clone(); n.add(Calendar.DAY_OF_MONTH, 1);
        long e = n.getTimeInMillis();
        List<Ev> out = new ArrayList<>();
        for (Ev ev : events) {
            long end = Math.max(ev.end, ev.start + 1);
            if (ev.start < e && end > s) out.add(ev);
        }
        return out;
    }

    @Override public boolean onKeyDown(int k, KeyEvent ev) {
        if (mode == 2) return super.onKeyDown(k, ev);
        if (k == KeyEvent.KEYCODE_STAR) { sync(true); return true; }
        if (mode == 1) {
            if (day.key(k)) return true;
            if (k == KeyEvent.KEYCODE_BACK) { show(0); return true; }
            return super.onKeyDown(k, ev);
        }
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: sel.add(Calendar.DAY_OF_MONTH, -1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: sel.add(Calendar.DAY_OF_MONTH, 1); break;
            case KeyEvent.KEYCODE_2: sel.add(Calendar.DAY_OF_MONTH, -7); break;
            case KeyEvent.KEYCODE_8: sel.add(Calendar.DAY_OF_MONTH, 7); break;
            case KeyEvent.KEYCODE_1: sel.add(Calendar.MONTH, -1); break;
            case KeyEvent.KEYCODE_3: sel.add(Calendar.MONTH, 1); break;
            case KeyEvent.KEYCODE_0: sel = today(); break;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: show(1); return true;
            default: return super.onKeyDown(k, ev);
        }
        month.invalidate();
        return true;
    }

    // ---------------------------------------------------------------- Monatsansicht
    final class MonthView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final SimpleDateFormat head = new SimpleDateFormat("LLLL yyyy", Locale.getDefault());
        private final String[] wd;

        MonthView(Context c) {
            super(c);
            p.setTypeface(font);
            wd = getResources().getStringArray(R.array.weekdays_short);
        }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(Punkt.BG);
            float w = getWidth(), h = getHeight();
            float colW = (w - 30) / 7f;
            // Kopf: Monat (wie Original: 24px, links 44px eingerueckt)
            p.setTextSize(24 * k); p.setColor(Punkt.FG); p.setTextAlign(Paint.Align.LEFT);
            String title = head.format(sel.getTime());
            title = title.substring(0, 1).toUpperCase(Locale.getDefault()) + title.substring(1);
            cv.drawText(title, 44, 30, p);
            // Wochentage
            p.setTextSize(19 * k); p.setTextAlign(Paint.Align.CENTER);
            float y0 = 42;
            for (int i = 0; i < 7; i++) { p.setColor(i == 6 ? Punkt.DIM : Punkt.FG); cv.drawText(wd[i], 30 + colW * i + colW / 2, y0 + 19, p); }
            // Raster
            Calendar first = (Calendar) sel.clone();
            first.set(Calendar.DAY_OF_MONTH, 1);
            int offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7;
            Calendar c = (Calendar) first.clone();
            c.add(Calendar.DAY_OF_MONTH, -offset);
            Calendar wk = Calendar.getInstance();
            wk.setFirstDayOfWeek(Calendar.MONDAY);
            wk.setMinimalDaysInFirstWeek(4);
            Calendar now = today();
            float rowH = (h - y0 - 26) / 6f;
            int month = sel.get(Calendar.MONTH);
            for (int r = 0; r < 6; r++) {
                float cy = y0 + 26 + rowH * r + rowH / 2;
                wk.setTimeInMillis(c.getTimeInMillis());
                boolean rowInMonth = false;
                Calendar probe = (Calendar) c.clone();
                for (int i = 0; i < 7; i++) { if (probe.get(Calendar.MONTH) == month) rowInMonth = true; probe.add(Calendar.DAY_OF_MONTH, 1); }
                if (!rowInMonth) break;
                p.setTextSize(17 * k); p.setColor(Punkt.DIM);
                cv.drawText(String.format(Locale.ROOT, "%02d", wk.get(Calendar.WEEK_OF_YEAR)), 15, cy + 6, p);
                for (int i = 0; i < 7; i++) {
                    float cx = 30 + colW * i + colW / 2;
                    boolean inMonth = c.get(Calendar.MONTH) == month;
                    if (inMonth) {
                        boolean isSel = same(c, sel), isToday = same(c, now);
                        p.setTextSize(19 * k);
                        if (isSel) {
                            p.setColor(Punkt.FG);
                            cv.drawCircle(cx, cy, Math.min(rowH, colW) / 2 - 1, p);
                            p.setColor(Punkt.BG);
                        } else {
                            p.setColor(i == 6 ? Punkt.DIM : Punkt.FG);
                        }
                        p.setFakeBoldText(isToday);
                        cv.drawText(String.valueOf(c.get(Calendar.DAY_OF_MONTH)), cx, cy + 7, p);
                        p.setFakeBoldText(false);
                        if (isToday && !isSel) { p.setColor(Punkt.FG); cv.drawRect(cx - 8, cy + 10, cx + 8, cy + 11.5f, p); }
                        if (!on(c).isEmpty()) {
                            p.setColor(isSel ? Punkt.BG : Punkt.FG);
                            cv.drawCircle(cx + 10, cy - 9, 2.2f, p);
                        }
                    }
                    c.add(Calendar.DAY_OF_MONTH, 1);
                }
            }
            statuszeile(cv, p, w, h);
        }
    }

    /** Status wie in den anderen Apps unten mittig (auf einem Streifen ueber dem Raster). */
    void statuszeile(Canvas cv, Paint p, float w, float h) {
        if (status.isEmpty()) return;
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(Punkt.BG); cv.drawRect(0, h - 22 * k, w, h, p);
        p.setTextSize(14 * k); p.setColor(Punkt.DIM);
        String s = Punkt.fit(p, status, w - 10);
        cv.drawText(s, Math.max(5, (w - p.measureText(s)) / 2), h - 5 * k, p);
    }

    static boolean same(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    // ---------------------------------------------------------------- Tagesansicht
    final class DayView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private List<Ev> list = new ArrayList<>();
        private int pos;
        private boolean detail;
        private final SimpleDateFormat dayFmt = new SimpleDateFormat(getString(R.string.day_pattern), Locale.getDefault());
        private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());

        DayView(Context c) { super(c); p.setTypeface(font); }

        void open() { list = on(sel); pos = 0; detail = false; }

        boolean key(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (detail) return true;
                    if (pos > 0) pos--; else { sel.add(Calendar.DAY_OF_MONTH, -1); open(); }
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (detail) return true;
                    if (pos < list.size() - 1) pos++; else { sel.add(Calendar.DAY_OF_MONTH, 1); open(); }
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                    if (!list.isEmpty()) detail = !detail;
                    break;
                case KeyEvent.KEYCODE_POUND:
                    // Verbindung zum Ort des Termins, Ankunft zum Beginn
                    if (detail && !list.get(pos).location.isEmpty()) {
                        Ev t = list.get(pos);
                        try {
                            startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.karte", "de.schlenstedt.mp02.karte.MainActivity")
                                .putExtra("ziel", t.location).putExtra("an", t.start));
                        } catch (Exception x) { status = getString(R.string.departures_not_installed); invalidate(); }
                    }
                    return true;
                case KeyEvent.KEYCODE_5:
                    // Ort des Termins auf der Karte suchen (dort Punkt auf dem Treffer = Fussweg)
                    if (detail && !list.get(pos).location.isEmpty()) {
                        try {
                            startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.karte", "de.schlenstedt.mp02.karte.MainActivity")
                                .putExtra("suche", list.get(pos).location));
                        } catch (Exception x) { status = getString(R.string.maps_not_installed); invalidate(); }
                        return true;
                    }
                    return false;
                case KeyEvent.KEYCODE_BACK:
                    if (!detail) return false;
                    detail = false;
                    break;
                default: return false;
            }
            invalidate();
            return true;
        }

        private String when(Ev e) {
            if (e.allDay) return getString(R.string.all_day);
            Calendar s = Calendar.getInstance(); s.setTimeInMillis(e.start);
            if (!same(s, sel)) return getString(R.string.until, hm.format(e.end));
            return e.end > e.start ? hm.format(e.start) + "–" + hm.format(e.end) : hm.format(e.start);
        }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(Punkt.BG);
            float w = getWidth();
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(24 * k); p.setColor(Punkt.FG);
            cv.drawText(dayFmt.format(sel.getTime()), 20, 30, p);
            inhalt(cv, w);
            statuszeile(cv, p, w, getHeight());
        }

        private void inhalt(Canvas cv, float w) {
            if (list.isEmpty()) {
                p.setTextSize(20 * k); p.setColor(Punkt.DIM);
                cv.drawText(getString(R.string.no_events), 20, 90, p);
                return;
            }
            if (detail) {
                Ev e = list.get(pos);
                float y = 70;
                p.setTextSize(22 * k); p.setColor(Punkt.FG);
                for (String line : wrap(e.title.isEmpty() ? getString(R.string.untitled) : e.title, w - 40, 3)) { cv.drawText(line, 20, y, p); y += 28 * k; }
                p.setTextSize(19 * k); p.setColor(Punkt.DIM);
                cv.drawText(when(e), 20, y + 4, p); y += 30 * k;
                if (!e.location.isEmpty()) for (String line : wrap(e.location, w - 40, 2)) { cv.drawText(line, 20, y, p); y += 24 * k; }
                if (!e.cal.isEmpty()) cv.drawText(e.cal, 20, y, p);
                if (!e.location.isEmpty() && status.isEmpty() && Punkt.hinweiseAn(getContext())) { p.setTextSize(14 * k); cv.drawText(getString(R.string.hint_event_place), 20, getHeight() - 8, p); } // Tastenhinweis
                return;
            }
            // Liste: ausgewaehlter Eintrag hell, uebrige gedimmt (Punkt-Listenstil)
            int first = Math.max(0, Math.min(pos - 1, list.size() - 4));
            float y = 72;
            for (int i = first; i < list.size() && i < first + 4; i++) {
                Ev e = list.get(i);
                boolean on = i == pos;
                p.setColor(on ? Punkt.FG : Punkt.DIM);
                p.setTextSize((on ? 22 : 19) * k);
                cv.drawText(ellipsize(e.title.isEmpty() ? getString(R.string.untitled) : e.title, w - 40), 20, y, p);
                p.setTextSize(16 * k);
                cv.drawText(when(e), 20, y + 20 * k, p);
                y += 46 * k;
            }
        }

        private String ellipsize(String s, float max) {
            if (p.measureText(s) <= max) return s;
            while (s.length() > 1 && p.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
            return s + "…";
        }

        private List<String> wrap(String s, float max, int lines) {
            List<String> out = new ArrayList<>();
            String rest = s.trim();
            while (!rest.isEmpty() && out.size() < lines) {
                int n = p.breakText(rest, true, max, null);
                if (n < rest.length()) { int sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp; }
                String line = rest.substring(0, n).trim();
                rest = rest.substring(n).trim();
                if (out.size() == lines - 1 && !rest.isEmpty()) line = ellipsize(line + " " + rest, max);
                out.add(line);
            }
            return out;
        }
    }

    // ---------------------------------------------------------------- Einrichtung
    private View buildSetup() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(Punkt.BG);
        l.setPadding(20, 10, 20, 10);
        TextView t = new TextView(this);
        t.setText(status.isEmpty() ? getString(R.string.connect_icloud) : status);
        t.setTextColor(Punkt.FG); t.setTextSize(18); t.setTypeface(font);
        l.addView(t);
        final EditText user = field(getString(R.string.apple_id), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        user.setText(Sync.prefs(this).getString("user", ""));
        final EditText pass = field(getString(R.string.app_password), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        l.addView(user); l.addView(pass);
        TextView hint = new TextView(this);
        hint.setText(getString(R.string.dot_key_save));
        hint.setTextColor(Punkt.DIM); hint.setTextSize(14); hint.setTypeface(font);
        l.addView(hint);
        View.OnKeyListener save = new View.OnKeyListener() {
            @Override public boolean onKey(View v, int k, KeyEvent e) {
                if (e.getAction() != KeyEvent.ACTION_DOWN || (k != KeyEvent.KEYCODE_DPAD_CENTER && k != KeyEvent.KEYCODE_ENTER)) return false;
                if (user.getText().toString().trim().isEmpty() || pass.getText().toString().trim().isEmpty()) return false;
                Sync.prefs(MainActivity.this).edit().putString("user", user.getText().toString().trim())
                        .putString("pass", pass.getText().toString().trim()).apply();
                status = "";
                show(0);
                sync(true);
                return true;
            }
        };
        user.setOnKeyListener(save); pass.setOnKeyListener(save);
        return l;
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Punkt.FG));
        e.setDefaultFocusHighlightEnabled(false);
        e.setHint(hint); e.setInputType(type); e.setSingleLine(true);
        e.setTextColor(Punkt.FG); e.setHintTextColor(Punkt.DIM); e.setTypeface(font); e.setTextSize(16);
        e.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        e.setGravity(Gravity.CENTER_VERTICAL);
        return e;
    }
}
