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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Eingabe;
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
    private int mode; // 0 Monat, 1 Tag, 2 Einrichtung, 3 Aktionen zum Termin, 4 Formular, 5 Loeschen bestaetigen
    private volatile boolean syncing;
    private String status = "";
    // Bearbeiten (nur mit Androids Kalenderspeicher, siehe Agenda)
    private Punkt.Liste aktionen;
    private Ev offen;                  // Termin in Aktionen/Formular; id < 0 = neu
    private final List<View> felder = new ArrayList<>();
    private Eingabe fTitel, fDatum, fBeginn, fEnde, fOrt, fErinnerung;
    private TextView fKalender, fSpeichern, fKopf;
    private List<Agenda.Kal> kalender = new ArrayList<>();
    private int kalPos;
    private final android.os.Handler h = new android.os.Handler();
    private final Runnable neuLaden = new Runnable() { @Override public void run() { neuLaden(); } };
    private final android.database.ContentObserver beobachter = new android.database.ContentObserver(h) {
        @Override public void onChange(boolean selbst) { h.removeCallbacks(neuLaden); h.postDelayed(neuLaden, 600); }
    };
    private boolean beobachtet;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        k = Punkt.scale(this);
        font = Punkt.FONT; // Systemschrift wie alle Punkt-Apps (einheitliches Bild, keine eigene Schriftdatei laden)
        sel = today();
        month = new MonthView(this);
        day = new DayView(this);
        events = Sync.load(this);
        Erinnerung.plan(this, events);
        Erinnerung.job(this);
        // Kalenderspeicher (Termine lesen/schreiben, falls vorhanden) und /sdcard/MP02/heute.txt („Guten Morgen“ im
        // Wecker); ohne die jeweilige Erlaubnis faellt nur das Betreffende weg
        List<String> fehlt = new ArrayList<>();
        List<String> wunsch = new ArrayList<>();
        if (Agenda.vorhanden(this)) { // ohne Kalenderspeicher (Punkt-Firmware) nicht danach fragen
            wunsch.add(android.Manifest.permission.READ_CALENDAR);
            wunsch.add(android.Manifest.permission.WRITE_CALENDAR);
        }
        wunsch.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
        wunsch.add(android.Manifest.permission.READ_CONTACTS); // Geburtstage
        for (String r : wunsch)
            if (checkSelfPermission(r) != android.content.pm.PackageManager.PERMISSION_GRANTED) fehlt.add(r);
        if (!fehlt.isEmpty()) requestPermissions(fehlt.toArray(new String[0]), 1);
        // Extra „einrichten“ (Ersteinrichtung im Helfer): gleich die Anmeldung zeigen, auch wenn schon eingerichtet
        boolean einrichten = getIntent() != null && getIntent().getBooleanExtra("einrichten", false);
        show(Sync.bereit(this) && !einrichten ? 0 : 2);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        // Zugriff auf den Kalenderspeicher neu erhalten: von dort lesen, Erinnerungen und Auftrag neu stellen
        events = Sync.load(this);
        Erinnerung.plan(this, events);
        Erinnerung.job(this);
        beobachten(true);
        if (mode == 2 && Sync.bereit(this)) show(0); else refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this); // Farbe kann im Helfer geaendert worden sein
        if (setup != null) setup.setBackgroundColor(Punkt.BG);
        if (Agenda.aktiv(this)) { beobachten(true); neuLaden(); return; } // der Sync-Adapter haelt den Speicher aktuell
        events = Sync.load(this);   // der Hintergrundabgleich kann inzwischen neue Termine geholt haben
        if (mode == 1) day.aktualisieren();
        refresh();
        long last = Sync.prefs(this).getLong("last", 0);
        if (mode != 2 && Sync.hasLogin(this) && System.currentTimeMillis() - last > SYNC_AGE) sync(false);
    }

    @Override protected void onPause() {
        super.onPause();
        beobachten(false);
    }

    /** Aenderungen im Kalenderspeicher (Abgleich des Sync-Adapters) nur verfolgen, solange die App sichtbar ist. */
    private void beobachten(boolean an) {
        if (an == beobachtet) return;
        if (an) {
            if (!Agenda.aktiv(this)) return;
            getContentResolver().registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true, beobachter);
        } else getContentResolver().unregisterContentObserver(beobachter);
        beobachtet = an;
    }

    /** Termine neu aus dem Speicher lesen; Tagesansicht behaelt ihre Auswahl. */
    private void neuLaden() {
        events = Sync.load(this);
        if (syncing) { syncing = false; status = ""; }
        if (mode == 1) day.aktualisieren();
        refresh();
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
        else if (m == 2) setContentView(setup = buildSetup());
    }

    /** Zurueck in die Tagesansicht, Auswahl auf dem Termin, der gerade bearbeitet wurde (sonst die erste Zeile). */
    private void zurTagesansicht(long start) {
        mode = 1;
        day.open();
        if (start > 0) day.waehle(start);
        setContentView(day);
    }

    private boolean online() {
        NetworkInfo n = ((ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private void sync(final boolean manual) {
        if (syncing) return;
        if (!online()) { if (manual) melde(getString(R.string.common_no_connection)); return; }
        if (Agenda.aktiv(this)) {
            // Der Sync-Adapter gleicht ab; der Beobachter liest danach neu. Meldung verschwindet spaetestens nach 8 s.
            Agenda.abgleichen(this);
            syncing = true;
            status = getString(R.string.syncing);
            refresh();
            h.postDelayed(new Runnable() { @Override public void run() { if (syncing) { syncing = false; status = ""; refresh(); } } }, 8000);
            return;
        }
        syncing = true;
        if (manual) { status = getString(R.string.syncing); refresh(); }   // von selbst: still, der Kalender bleibt sichtbar
        new Thread(new Runnable() {
            @Override public void run() {
                final String err = Sync.run(MainActivity.this);
                final List<Ev> fresh = Sync.load(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        syncing = false;
                        events = fresh;
                        status = "";
                        if (mode == 1) day.aktualisieren();
                        boolean anmeldung = err != null && err.equals(getString(R.string.wrong_password));
                        if (anmeldung && (manual || events.isEmpty())) { status = err; show(2); status = ""; }   // sonst bleibt der gespeicherte Kalender nutzbar
                        else if (err != null && (manual || anmeldung)) melde(err);
                        else refresh();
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

    /**
     * Formular: hoch/runter/Punkt vor den Feldern abfangen (sonst verbraucht die ScrollView die Pfeile).
     * Zurueck geht normal weiter: im Feld loescht es ein Zeichen (Punkt-Tastatur), im leeren Feld schliesst es.
     */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        if (mode == 4 && (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN
                || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) formTaste(c);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int k, KeyEvent ev) {
        if (mode == 2) {
            if (k == KeyEvent.KEYCODE_BACK && Sync.bereit(this)) { show(0); return true; }   // schon eingerichtet: zurueck zum Kalender
            return super.onKeyDown(k, ev);
        }
        if (mode == 3 || mode == 5) return listenTaste(k) || super.onKeyDown(k, ev);
        if (mode == 4) return formTaste(k) || super.onKeyDown(k, ev);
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
            // Masse aus Punkts Kalender (activity_main): Wochenspalte 40, sieben Spalten zu 40, sechs Zeilen zu 28 ab 67,
            // Monat ab 44 = linke Kante von „MO“. Feste Groessen wie dort (px): groessere Ziffern passen nicht in den Kreis.
            float g = Math.min(k, 1f), colW = (w - 40) / 7f, rowH = (h - 72) / 6f;
            float radius = Math.min(13.5f, Math.min(rowH, colW) / 2 - 0.5f);   // Nachbarkreise beruehren sich nie
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(24 * g); p.setColor(Punkt.FG); p.setTextAlign(Paint.Align.LEFT);
            String title = head.format(sel.getTime());
            title = title.substring(0, 1).toUpperCase(Locale.getDefault()) + title.substring(1);
            cv.drawText(title, 44, 30, p);
            // Wochentage
            p.setTextSize(19 * g); p.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) { p.setColor(i == 6 ? Punkt.DIM : Punkt.FG); cv.drawText(wd[i], Math.round(40 + colW * (i + 0.5f)), 61, p); }
            // Raster
            Calendar c = (Calendar) sel.clone();
            c.set(Calendar.DAY_OF_MONTH, 1);
            int spalte = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7, tage = c.getActualMaximum(Calendar.DAY_OF_MONTH);
            c.setFirstDayOfWeek(Calendar.MONDAY);
            c.setMinimalDaysInFirstWeek(4);
            Calendar now = today();
            for (int tag = 1, r = 0; tag <= tage; r++, spalte = 0) {
                float cy = Math.round(67 + rowH * (r + 0.5f)), grund = cy + 6;
                p.setTextSize(17 * g); p.setColor(Punkt.DIM);
                cv.drawText(String.format(Locale.ROOT, "%02d", c.get(Calendar.WEEK_OF_YEAR)), 20, grund, p);
                p.setTextSize(19 * g);
                for (int i = spalte; i < 7 && tag <= tage; i++, tag++) {
                    float cx = Math.round(40 + colW * (i + 0.5f));
                    int farbe = i == 6 ? Punkt.DIM : Punkt.FG;
                    if (same(c, sel)) {                     // gewaehlter Tag: voller Kreis (bei Punkt: heute)
                        p.setColor(Punkt.FG);
                        cv.drawCircle(cx, cy, radius, p);
                        farbe = Punkt.BG;
                    } else if (same(c, now)) {              // heute, wenn ein anderer Tag gewaehlt ist: derselbe Kreis als Ring
                        p.setColor(Punkt.FG); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1);
                        cv.drawCircle(cx, cy, radius, p);
                        p.setStyle(Paint.Style.FILL);
                    }
                    p.setColor(farbe);
                    cv.drawText(String.valueOf(tag), cx, grund, p);
                    // Termine: ein Punkt mittig unter der Zahl, in ihrer Farbe: 3 Bildpunkte, 3 unter der Ziffer, 1 vor dem Ring
                    if (!on(c).isEmpty()) cv.drawCircle(cx + 0.5f, grund + 4.5f, 1.5f, p);
                    c.add(Calendar.DAY_OF_MONTH, 1);
                }
            }
            statuszeile(cv, p, w, h);
        }
    }

    /** Meldung wie bei Punkt: steht kurz allein und mittig, hoechstens zwei Zeilen. */
    void statuszeile(Canvas cv, Paint p, float w, float h) {
        if (status.isEmpty()) return;
        p.setTextAlign(Paint.Align.LEFT);
        cv.drawColor(Punkt.BG);
        Punkt.mittig(cv, p, w, h, k, status, Punkt.FG);
    }

    static boolean same(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    // ---------------------------------------------------------------- Tagesansicht
    /**
     * Oben der Tag, darunter je Termin Titel (20) und Zeit (16), der gewaehlte weiss, die uebrigen grau. Alles an einer
     * linken Kante, nur ganze Eintraege. Geoeffneter Termin: Titel, Zeit und Dauer, Ort, Kalender, Notiz; hoch/runter blaettert.
     * Bewusst nicht Punkts 40/24-Liste: So stehen vier Termine mit Beginn und Ende auf einen Blick da (Moritz, 22.12.2026).
     */
    final class DayView extends View {
        private static final float X = 20, KOPF = 30, OBEN = 70, TITEL = 20, ZEIT = 16, ABSTAND = 45, ZEILE = 26, UNTEN = 12;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private List<Ev> list = new ArrayList<>();
        private int pos;
        private boolean detail;
        private int oben, sicht = 1, gesamt; // geoeffneter Termin: erste sichtbare Zeile, Zeilen je Seite, Zeilen insgesamt
        private final SimpleDateFormat dayFmt = new SimpleDateFormat(getString(R.string.day_pattern), Locale.getDefault());
        private final SimpleDateFormat kurz = new SimpleDateFormat(getString(R.string.day_short), Locale.getDefault());
        private final SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.getDefault());

        DayView(Context c) { super(c); p.setTypeface(font); }

        private boolean plus; // Zeile „Neuer Termin“ am Ende (nur mit beschreibbarem Kalender im Kalenderspeicher)

        void open() { list = on(sel); plus = kannAnlegen(); pos = 0; detail = false; oben = 0; laufText = null; }

        int zeilen() { return list.size() + (plus ? 1 : 0); }

        private String titel(Ev e) { return e.title.isEmpty() ? getString(R.string.untitled) : e.title; }

        /** Nach neuem Laden: denselben Termin ausgewaehlt lassen (Detailansicht nur, wenn es ihn noch gibt). */
        void aktualisieren() {
            String uid = pos < list.size() ? list.get(pos).uid : null;
            list = on(sel); plus = kannAnlegen();
            int neu = -1;
            for (int i = 0; uid != null && i < list.size(); i++) if (uid.equals(list.get(i).uid)) { neu = i; break; }
            if (neu < 0) detail = false;
            pos = neu >= 0 ? neu : Math.max(0, Math.min(pos, zeilen() - 1));
            invalidate();
        }

        void waehle(long start) {
            for (int i = 0; i < list.size(); i++) if (list.get(i).start == start) { pos = i; return; }
        }

        boolean key(int k) {
            switch (k) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (detail) { blaettern(-1); return true; }
                    if (pos > 0) pos--; else { sel.add(Calendar.DAY_OF_MONTH, -1); open(); }
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (detail) { blaettern(1); return true; }
                    if (pos < zeilen() - 1) pos++; else { sel.add(Calendar.DAY_OF_MONTH, 1); open(); }
                    break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                    if (plus && pos == list.size()) { formular(null); return true; }
                    if (list.isEmpty()) break;
                    if (detail && Agenda.aktiv(MainActivity.this)) { zeigeAktionen(list.get(pos)); return true; }
                    detail = !detail; oben = 0;
                    break;
                case KeyEvent.KEYCODE_POUND:
                    // Verbindung zum Ort des Termins, Ankunft zum Beginn
                    if (detail && !list.get(pos).location.isEmpty()) {
                        Ev t = list.get(pos);
                        try {
                            startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.karte", "de.schlenstedt.mp02.karte.MainActivity")
                                .putExtra("ziel", t.location).putExtra("an", t.start));
                        } catch (Exception x) { melde(getString(R.string.departures_not_installed)); }
                    }
                    return true;
                case KeyEvent.KEYCODE_5:
                    // Ort des Termins auf der Karte suchen (dort Punkt auf dem Treffer = Fussweg)
                    if (detail && !list.get(pos).location.isEmpty()) {
                        try {
                            startActivity(new android.content.Intent().setClassName("de.schlenstedt.mp02.karte", "de.schlenstedt.mp02.karte.MainActivity")
                                .putExtra("suche", list.get(pos).location));
                        } catch (Exception x) { melde(getString(R.string.maps_not_installed)); }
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
            Calendar tag = (Calendar) sel.clone(); long an = tag.getTimeInMillis();
            tag.add(Calendar.DAY_OF_MONTH, 1); long aus = tag.getTimeInMillis();
            if (e.end > aus) return e.start <= an ? getString(R.string.all_day) : getString(R.string.from, hm.format(e.start));   // geht ueber diesen Tag hinaus
            if (!same(s, sel)) return getString(R.string.until, hm.format(e.end));
            return e.end > e.start ? hm.format(e.start) + "–" + hm.format(e.end) : hm.format(e.start);
        }

        /** Zeit und Dauer des ganzen Termins (nicht nur des gezeigten Tags) fuer die Einzelheiten. */
        private String zeitraum(Ev e) {
            Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
            a.setTimeInMillis(e.start); b.setTimeInMillis(Math.max(e.start, e.end - 1)); // Ende um Mitternacht zaehlt zum Vortag
            if (e.allDay) {
                if (same(a, b)) return getString(R.string.all_day);
                return kurz.format(a.getTime()) + " – " + kurz.format(b.getTime()) + ", " + getString(R.string.dur_days, Math.round((e.end - e.start) / 86400000f));
            }
            if (e.end <= e.start) return hm.format(e.start);
            long min = (e.end - e.start) / 60000;
            String d = min < 60 ? "" : getString(R.string.dur_h, min / 60);
            if (min % 60 != 0 || min < 60) d += (d.isEmpty() ? "" : " ") + getString(R.string.dur_min, min % 60);
            if (same(a, b)) return hm.format(e.start) + "–" + hm.format(e.end) + ", " + d;
            return kurz.format(e.start) + " " + hm.format(e.start) + " – " + kurz.format(e.end) + " " + hm.format(e.end) + ", " + d;
        }

        /** Seitenweise; die letzte Zeile der alten Seite steht oben auf der neuen. */
        private void blaettern(int d) {
            oben = Math.max(0, Math.min(Math.max(0, gesamt - sicht), oben + d * Math.max(1, sicht - 1)));
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(Punkt.BG);
            float w = getWidth(), h = getHeight();
            if (!status.isEmpty()) { statuszeile(cv, p, w, h); return; }
            String rechts = detail ? einzelheiten(cv, w, h) : liste(cv, w, h);
            float platz = w - 2 * X;
            if (rechts != null) { // „2/6“: es gibt mehr, als auf den Bildschirm passt
                p.setTextSize(ZEIT * k); p.setColor(Punkt.DIM);
                float rw = p.measureText(rechts);
                cv.drawText(rechts, w - X - rw, KOPF * k, p);
                platz -= rw + 12;
            }
            p.setTextSize(24 * k); p.setColor(Punkt.FG);
            cv.drawText(Punkt.fit(p, dayFmt.format(sel.getTime()), platz), X, KOPF * k, p);
        }

        private String liste(Canvas cv, float w, float h) {
            int n = zeilen();
            float y = OBEN * k;
            if (list.isEmpty()) {
                p.setTextSize(TITEL * k); p.setColor(Punkt.DIM);
                cv.drawText(getString(R.string.no_events), X, y, p);
                if (plus) { p.setColor(Punkt.FG); cv.drawText(getString(R.string.ed_new_event), X, y + ABSTAND * k, p); }
                return null;
            }
            int passen = 1 + (int) Math.max(0, (h - (OBEN + 19) * k - UNTEN) / (ABSTAND * k));
            int first = Math.max(0, Math.min(pos - 1, n - passen));
            for (int i = first; i < n && i < first + passen; i++, y += ABSTAND * k) {
                boolean an = i == pos;
                p.setTextSize(TITEL * k); p.setColor(an ? Punkt.FG : Punkt.DIM);
                if (i == list.size()) { cv.drawText(getString(R.string.ed_new_event), X, y, p); continue; }
                Ev e = list.get(i);
                if (an) lauf(cv, titel(e), y, w - 2 * X); else cv.drawText(Punkt.fit(p, titel(e), w - 2 * X), X, y, p);
                p.setTextSize(ZEIT * k);
                cv.drawText(when(e), X, y + 19 * k, p);
            }
            return n > passen ? (pos + 1) + "/" + n : null;
        }

        private String einzelheiten(Canvas cv, float w, float h) {
            Ev e = list.get(pos);
            p.setTextSize(TITEL * k);
            List<String> z = new ArrayList<>();
            float b = w - 2 * X;
            umbruch(z, titel(e), b);
            int weiss = z.size();
            umbruch(z, zeitraum(e), b);
            if (!e.location.isEmpty()) umbruch(z, e.location, b);
            if (!e.cal.isEmpty()) umbruch(z, e.cal, b);
            int notiz = z.size();
            if (!e.note.isEmpty()) { z.add(""); umbruch(z, e.note, b); }
            sicht = 1 + (int) Math.max(0, (h - OBEN * k - UNTEN) / (ZEILE * k));
            gesamt = z.size();
            oben = Math.max(0, Math.min(oben, gesamt - sicht));
            float y = OBEN * k;
            for (int i = oben; i < gesamt && i < oben + sicht; i++, y += ZEILE * k) {
                p.setColor(i < weiss || i >= notiz ? Punkt.FG : Punkt.DIM);
                cv.drawText(z.get(i), X, y, p);
            }
            if (gesamt <= sicht) return null;
            int schritt = Math.max(1, sicht - 1);
            return ((oben + schritt - 1) / schritt + 1) + "/" + ((gesamt - sicht + schritt - 1) / schritt + 1);
        }

        /** Umbruch am Wortende; Absaetze bleiben, zu lange Woerter (Adressen im Netz) werden geteilt. */
        private void umbruch(List<String> out, String s, float b) {
            for (String absatz : s.split("\n", -1)) {
                String rest = absatz.trim();
                do {
                    int n = p.breakText(rest, true, b, null);
                    if (n < rest.length()) { int sp = rest.lastIndexOf(' ', n); if (sp > 0) n = sp; n = Math.max(1, n); }
                    out.add(rest.substring(0, n).trim());
                    rest = rest.substring(n).trim();
                } while (!rest.isEmpty());
            }
        }

        // Gewaehlter Titel zu lang: laeuft wie in Punkts Listen nach einer Pause zweimal durch, dann steht er gekuerzt
        private String laufText;
        private long laufSeit;

        private void lauf(Canvas cv, String s, float y, float b) {
            float tw = p.measureText(s);
            if (tw <= b) { laufText = null; cv.drawText(s, X, y, p); return; }
            long jetzt = android.os.SystemClock.uptimeMillis();
            if (!s.equals(laufText)) { laufText = s; laufSeit = jetzt; }
            float weg = tw + 40 * k;
            long pause = 1500, runde = pause + (long) (weg / (28 * k) * 1000), t = jetzt - laufSeit;
            long inRunde = t % runde - pause;
            if (t >= 2 * runde || inRunde < 0) {
                cv.drawText(Punkt.fit(p, s, b), X, y, p);
                if (t < 2 * runde) postInvalidateDelayed(-inRunde);
                return;
            }
            float x = X - weg * inRunde / (runde - pause);
            cv.save(); cv.clipRect(X, y - TITEL * k * 1.2f, X + b, y + TITEL * k * 0.4f);
            cv.drawText(s, x, y, p); cv.drawText(s, x + weg, y, p);
            cv.restore();
            postInvalidateDelayed(50);
        }
    }

    // ---------------------------------------------------------------- Bearbeiten (Kalenderspeicher)
    private static final String BEARBEITEN = "bearbeiten", LOESCHEN = "loeschen", NEIN = "nein", JA = "ja";

    boolean kannAnlegen() { return Agenda.aktiv(this) && Agenda.darfSchreiben(this) && !Agenda.beschreibbar(this).isEmpty(); }

    private Punkt.Liste liste() {
        if (aktionen == null) aktionen = new Punkt.Liste(this);
        return aktionen;
    }

    /** Punkt im geoeffneten Termin: Bearbeiten oder Loeschen (Serien und fremde Kalender nur ansehen). */
    private void zeigeAktionen(Ev e) {
        if (e.serie) { status = getString(R.string.ed_series); day.invalidate(); h.postDelayed(this::statusWeg, 4000); return; }
        if (!e.schreibbar || !Agenda.darfSchreiben(this)) { status = getString(R.string.ed_read_only); day.invalidate(); h.postDelayed(this::statusWeg, 4000); return; }
        offen = e;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.ed_edit), null, BEARBEITEN));
        it.add(new Punkt.Item(getString(R.string.ed_delete), null, LOESCHEN));
        Punkt.Liste l = liste();
        l.set(it, 0);
        mode = 3;
        setContentView(l);
        l.requestFocus();
    }

    /** Meldung kurz allein zeigen, danach wieder den Kalender. */
    private void melde(String s) {
        status = s; refresh();
        h.removeCallbacks(statusWeg); h.postDelayed(statusWeg, 3000);
    }
    private final Runnable statusWeg = this::statusWeg;

    private void statusWeg() { if (!syncing) { status = ""; refresh(); } }

    private void frageLoeschen() {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.ed_no), null, NEIN));
        it.add(new Punkt.Item(getString(R.string.ed_yes_delete), offen.title, JA));
        Punkt.Liste l = liste();
        l.set(it, 0);
        mode = 5;
        setContentView(l);
        l.requestFocus();
    }

    private boolean listenTaste(int k) {
        Punkt.Liste l = liste();
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: l.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: l.move(1); return true;
            case KeyEvent.KEYCODE_BACK: zurTagesansicht(offen == null ? 0 : offen.start); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                Object tag = l.current() == null ? null : l.current().tag;
                if (BEARBEITEN.equals(tag)) formular(offen);
                else if (LOESCHEN.equals(tag)) frageLoeschen();
                else if (NEIN.equals(tag)) zurTagesansicht(offen.start);
                else if (JA.equals(tag)) {
                    boolean ok = Agenda.loeschen(this, offen.id);
                    nachAenderung(ok ? getString(R.string.ed_deleted) : getString(R.string.ed_save_failed), 0);
                }
                return true;
            }
            default: return false;
        }
    }

    /** Formular fuer einen neuen (e == null, am gewaehlten Tag) oder vorhandenen Termin. */
    private void formular(Ev e) {
        kalender = Agenda.beschreibbar(this);
        if (kalender.isEmpty() || !Agenda.darfSchreiben(this)) { status = getString(R.string.ed_read_only); refresh(); return; }
        offen = e;
        SimpleDateFormat dFmt = new SimpleDateFormat("dd.MM.yyyy", Locale.ROOT), tFmt = new SimpleDateFormat("HH:mm", Locale.ROOT);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(Punkt.BG);
        l.setPadding(16, 4, 16, 8);
        fKopf = zeile(getString(e == null ? R.string.ed_new_header : R.string.ed_edit_header), false);
        fKopf.setTextSize(20);
        l.addView(fKopf);
        felder.clear();
        fTitel = feld(l, R.string.ed_f_title, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        fDatum = feld(l, R.string.ed_f_date, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE);
        fBeginn = feld(l, R.string.ed_f_start, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        fEnde = feld(l, R.string.ed_f_end, InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        fOrt = feld(l, R.string.ed_f_location, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        fErinnerung = feld(l, R.string.ed_f_reminder, InputType.TYPE_CLASS_NUMBER);
        fKalender = zeile("", true);
        l.addView(fKalender); felder.add(fKalender);
        fSpeichern = zeile(getString(R.string.ed_save), true);
        l.addView(fSpeichern); felder.add(fSpeichern);
        kalPos = 0;
        if (e == null) {
            fDatum.setText(dFmt.format(sel.getTime()));
            fErinnerung.setText("15");
        } else {
            fTitel.setText(e.title);
            fDatum.setText(dFmt.format(new java.util.Date(e.start)));
            if (!e.allDay) { fBeginn.setText(tFmt.format(new java.util.Date(e.start))); fEnde.setText(tFmt.format(new java.util.Date(e.end))); }
            fOrt.setText(e.location);
            if (e.rem >= 0) fErinnerung.setText(String.valueOf(e.rem));
            for (int i = 0; i < kalender.size(); i++) if (kalender.get(i).id == e.calId) kalPos = i;
        }
        kalenderZeigen();
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setBackgroundColor(Punkt.BG);
        sv.addView(l);
        mode = 4;
        setContentView(sv);
        fokus(0);
    }

    private Eingabe feld(LinearLayout l, int hint, int typ) {
        Eingabe f = new Eingabe(this, getString(hint));
        f.setInputType(typ);
        f.setTextSize(16);
        l.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        felder.add(f);
        return f;
    }

    /** Waehlbare Textzeile (Kalender, Speichern): markiert = hell, sonst gedimmt. */
    private TextView zeile(String text, boolean waehlbar) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(font);
        t.setTextSize(17);
        t.setTextColor(waehlbar ? Punkt.DIM : Punkt.FG);
        t.setPadding(4, 10, 4, 10);
        if (waehlbar) {
            t.setFocusable(true);
            t.setDefaultFocusHighlightEnabled(false);
            t.setOnFocusChangeListener((v, an) -> ((TextView) v).setTextColor(an ? Punkt.FG : Punkt.DIM));
        }
        return t;
    }

    private void kalenderZeigen() { fKalender.setText(getString(R.string.ed_f_calendar, kalender.get(kalPos).name)); }

    private int fokusPos() {
        for (int i = 0; i < felder.size(); i++) if (felder.get(i).hasFocus()) return i;
        return 0;
    }

    private void fokus(int i) {
        View v = felder.get(Math.max(0, Math.min(felder.size() - 1, i)));
        v.requestFocus();
        if (v instanceof Eingabe) ((Eingabe) v).setSelection(((Eingabe) v).getText().length());
    }

    private boolean formTaste(int k) {
        int i = fokusPos();
        switch (k) {
            case KeyEvent.KEYCODE_BACK: fTitel.hideKeyboard(); zurTagesansicht(offen == null ? 0 : offen.start); return true;
            case KeyEvent.KEYCODE_DPAD_UP: fokus(i - 1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: fokus(i + 1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                View v = felder.get(i);
                if (v == fKalender) { kalPos = (kalPos + 1) % kalender.size(); kalenderZeigen(); }
                else if (v == fSpeichern) speichern();
                else fokus(i + 1); // Punkt in einem Feld = weiter zum naechsten
                return true;
            }
            default: return false;
        }
    }

    private void meldung(String s) { fKopf.setText(s); fKopf.setTextColor(Punkt.FG); }

    private void speichern() {
        fTitel.hideKeyboard();
        Calendar tag = datum(fDatum.getText().toString());
        if (tag == null) { meldung(getString(R.string.ed_bad_date)); fokus(1); return; }
        String b = fBeginn.getText().toString().trim(), en = fEnde.getText().toString().trim();
        Ev e = new Ev();
        if (offen != null) { e.id = offen.id; e.calId = offen.calId; }
        e.title = fTitel.getText().toString().trim();
        e.location = fOrt.getText().toString().trim();
        String r = fErinnerung.getText().toString().trim();
        try { e.rem = r.isEmpty() ? -1 : Math.max(0, Integer.parseInt(r)); } catch (NumberFormatException x) { e.rem = -1; }
        if (b.isEmpty()) {
            // ganztags; ein mehrtaegiger Termin behaelt beim Bearbeiten seine Laenge
            e.allDay = true;
            e.start = tag.getTimeInMillis();
            int tage = 1;
            if (offen != null && offen.allDay) tage = (int) Math.max(1, Math.round((offen.end - offen.start) / 86400000.0));
            Calendar ende = (Calendar) tag.clone(); ende.add(Calendar.DAY_OF_MONTH, tage);
            e.end = ende.getTimeInMillis();
        } else {
            int[] von = zeit(b), bis = en.isEmpty() ? null : zeit(en);
            if (von == null) { meldung(getString(R.string.ed_bad_time)); fokus(2); return; }
            if (!en.isEmpty() && bis == null) { meldung(getString(R.string.ed_bad_time)); fokus(3); return; }
            Calendar s = (Calendar) tag.clone(); s.set(Calendar.HOUR_OF_DAY, von[0]); s.set(Calendar.MINUTE, von[1]);
            e.start = s.getTimeInMillis();
            if (bis == null) e.end = e.start + 3600000L; // ohne Ende: eine Stunde
            else {
                Calendar t = (Calendar) tag.clone(); t.set(Calendar.HOUR_OF_DAY, bis[0]); t.set(Calendar.MINUTE, bis[1]);
                e.end = t.getTimeInMillis();
                if (e.end <= e.start) { meldung(getString(R.string.ed_end_before)); fokus(3); return; }
            }
        }
        long id = Agenda.speichern(this, e, kalender.get(kalPos).id);
        sel = (Calendar) tag.clone();
        nachAenderung(getString(id >= 0 ? R.string.ed_saved : R.string.ed_save_failed), e.start);
    }

    /** Nach Speichern/Loeschen: neu lesen, Erinnerungen stellen, gleich abgleichen, zurueck in die Tagesansicht. */
    private void nachAenderung(String meldung, long start) {
        events = Sync.load(this);
        Erinnerung.plan(this, events);
        Agenda.abgleichen(this);
        status = meldung;
        h.postDelayed(this::statusWeg, 4000);
        zurTagesansicht(start);
    }

    /** „14.12.2026“, „14.12.26“, „14.12“, „14122026“, „1412“ (ohne Jahr = dieses Jahr). */
    static Calendar datum(String s) {
        String d = s.trim();
        int tagN, mon, jahr = Calendar.getInstance().get(Calendar.YEAR);
        try {
            String[] t = d.split("[.\\-/ ]+");
            if (t.length >= 2) {
                tagN = Integer.parseInt(t[0]); mon = Integer.parseInt(t[1]);
                if (t.length >= 3 && !t[2].isEmpty()) jahr = Integer.parseInt(t[2]);
            } else if (d.length() == 8 || d.length() == 6 || d.length() == 4) {
                tagN = Integer.parseInt(d.substring(0, 2)); mon = Integer.parseInt(d.substring(2, 4));
                if (d.length() > 4) jahr = Integer.parseInt(d.substring(4));
            } else return null;
        } catch (NumberFormatException x) { return null; }
        if (jahr < 100) jahr += 2000;
        if (mon < 1 || mon > 12 || tagN < 1 || jahr < 1970 || jahr > 2200) return null;
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(jahr, mon - 1, 1);
        if (tagN > c.getActualMaximum(Calendar.DAY_OF_MONTH)) return null;
        c.set(Calendar.DAY_OF_MONTH, tagN);
        return c;
    }

    /** „14:30“, „14.30“, „1430“, „930“, „14“ -> {Stunde, Minute}; null = ungueltig. */
    static int[] zeit(String s) {
        String d = s.trim();
        int hh, mm;
        try {
            String[] t = d.split("[:.\\- ]+");
            if (t.length >= 2) { hh = Integer.parseInt(t[0]); mm = Integer.parseInt(t[1]); }
            else if (d.length() >= 3 && d.length() <= 4) { hh = Integer.parseInt(d.substring(0, d.length() - 2)); mm = Integer.parseInt(d.substring(d.length() - 2)); }
            else if (d.length() >= 1 && d.length() <= 2) { hh = Integer.parseInt(d); mm = 0; }
            else return null;
        } catch (NumberFormatException x) { return null; }
        return hh >= 0 && hh <= 23 && mm >= 0 && mm <= 59 ? new int[]{hh, mm} : null;
    }

    // ---------------------------------------------------------------- Einrichtung
    /** Einrichtung wie Punkts Eingabezeilen: Titel 24 weiss, gewaehlte Zeile 40 weiss, die anderen 24 grau; „Speichern“ als Zeile. */
    private View buildSetup() {
        final float k = Punkt.scale(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(Punkt.BG);
        l.setPadding(0, (int) (14 * k), 0, 0);
        TextView t = new TextView(this);
        t.setText(status.isEmpty() ? getString(R.string.connect_icloud) : status);
        t.setTextColor(Punkt.FG); t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k); t.setTypeface(font);
        t.setPadding((int) ((Punkt.FOCUS_X + 3) * k), 0, (int) (6 * k), (int) (4 * k));
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.addView(t);
        final EditText user = field(getString(R.string.apple_id), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        user.setText(Sync.prefs(this).getString("user", ""));
        final EditText pass = field(getString(R.string.app_password), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final TextView speichern = new TextView(this);
        speichern.setText(getString(R.string.save)); speichern.setTypeface(font);
        speichern.setFocusable(true); speichern.setDefaultFocusHighlightEnabled(false);
        speichern.setOnFocusChangeListener((v, f) -> zeile(speichern, f));
        zeile(speichern, false);
        l.addView(user); l.addView(pass); l.addView(speichern);
        View.OnKeyListener save = new View.OnKeyListener() {
            @Override public boolean onKey(View v, int c, KeyEvent e) {
                if (e.getAction() != KeyEvent.ACTION_DOWN || (c != KeyEvent.KEYCODE_DPAD_CENTER && c != KeyEvent.KEYCODE_ENTER)) return false;
                if (v != speichern) { View n = v == user ? pass : speichern; n.requestFocus(); return true; }   // Punkt: weiter zur naechsten Zeile
                if (user.getText().toString().trim().isEmpty()) { user.requestFocus(); return true; }
                if (pass.getText().toString().trim().isEmpty()) { pass.requestFocus(); return true; }
                Sync.prefs(MainActivity.this).edit().putString("user", user.getText().toString().trim())
                        .putString("pass", pass.getText().toString().trim()).apply();
                status = "";
                show(0);
                Erinnerung.job(MainActivity.this);   // Abgleich im Hintergrund ab sofort, nicht erst beim naechsten Start
                sync(true);
                return true;
            }
        };
        user.setOnKeyListener(save); pass.setOnKeyListener(save); speichern.setOnKeyListener(save);
        return l;
    }

    /** Zeile wie in Punkts Listen: gewaehlt 40 weiss ab 5, sonst 24 grau ab 30. */
    private void zeile(TextView v, boolean gewaehlt) {
        float k = Punkt.scale(this);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, (gewaehlt ? Punkt.FOCUS_T : Punkt.ROW_T) * k);
        v.setTextColor(gewaehlt ? Punkt.FG : Punkt.DIM);
        if (v instanceof EditText) v.setHintTextColor(gewaehlt ? Punkt.FAINT : Punkt.DIM);
        v.setPadding((int) ((gewaehlt ? Punkt.FOCUS_X : Punkt.ROW_X) * k), 0, (int) (6 * k), 0);
        v.setMinHeight((int) ((gewaehlt ? Punkt.FOCUS_H : Punkt.ROW_H) * k));
    }

    private EditText field(String hint, int type) {
        final EditText e = new EditText(this);
        e.setBackground(null);
        e.setDefaultFocusHighlightEnabled(false);
        e.setHint(hint); e.setInputType(type); e.setSingleLine(true);
        e.setTypeface(font);
        e.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        e.setGravity(Gravity.CENTER_VERTICAL);
        e.setOnFocusChangeListener((v, f) -> zeile(e, f));
        zeile(e, false);
        return e;
    }
}
