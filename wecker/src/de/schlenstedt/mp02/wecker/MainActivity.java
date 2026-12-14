package de.schlenstedt.mp02.wecker;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Uhr wie das Punkt-Original (DeskClock): Wecker, Timer, Stoppuhr.
 * Wecker: Alles löschen, Neu, dann die Wecker; Punkt auf einem Wecker = Menue (Ausschalten/Anschalten, Bearbeiten, Löschen).
 * Bearbeiten: Einstellen, Wiederholungen ändern, Weckton (alle Toene aus /system/media/audio, mit Probehoeren).
 * Zeit stellen: hoch/runter oder Ziffern, Punkt = weiter. Nichts laeuft im Takt, ausser der sichtbaren Anzeige.
 * Dazu wie bei Mudita je Wecker oder als Standard: Anschwellen, Vorwecken, Schlummern (mit Hoechstzahl), Vibration;
 * und die Schlafenszeit (Zubettgehen/Aufwachen fuer Mo–Fr und Sa–So, Nicht stoeren, Einschlafen mit …).
 */
public class MainActivity extends Activity {
    static final int HAUPT = 0, WECKER = 1, MENUE = 2, STELLEN = 3, TON = 4, GROSS = 5;
    static final String[] TAGE_LANG = {"Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag"};
    static final String[][] ORDNER = {{"alarms", "Wecker"}, {"ringtones", "Klingelton"}, {"notifications", "Mitteilung"}, {"ui", "System"}};

    interface Wahl { void nimm(String eintrag); }
    interface Zahl { void nimm(int wert); }

    final Handler h = new Handler();
    Punkt.Liste liste;
    Stellen stellen;
    Gross gross;
    TextView titel, toast;
    int modus = HAUPT, selHaupt, selWecker;
    Plan.W w; // in Bearbeitung
    Wahl wahl;
    Runnable menueZurueck;
    MediaPlayer probe;
    boolean uhrZeigen; // Gross zeigt Stoppuhr (sonst laufenden Timer)
    boolean global; // Einstellungen gelten dem Standard (sonst dem Wecker w)
    Plan.W std;     // Standard in Bearbeitung
    Runnable tonZurueck;
    float k;

    final Runnable toastWeg = () -> toast.setVisibility(View.GONE);

    TextView text(float px, int farbe) {
        TextView t = new TextView(this);
        t.setTypeface(Punkt.FONT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * k);
        t.setTextColor(farbe);
        t.setSingleLine(true);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        k = Punkt.scale(this);
        liste = new Punkt.Liste(this);
        stellen = new Stellen(this);
        gross = new Gross(this);
        titel = text(24, Punkt.FG);
        titel.setPadding(Punkt.FOCUS_X, (int) (10 * k), 5, (int) (10 * k));
        toast = text(16, Punkt.DIM);
        toast.setGravity(Gravity.CENTER);
        toast.setPadding(5, 4, 5, 4);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(stellen);
        root.addView(gross);
        root.addView(titel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        toast.setVisibility(View.GONE);
        haupt();
        oeffne(getIntent());
        // „Guten Morgen“ liest /sdcard/MP02 (Wetter, Termine); ohne die Erlaubnis zeigt es nur Gruss und Akku
        if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); oeffne(i); }

    /** Der Helfer verweist hierher („Sanft wecken“ und Schlafenszeit wohnen jetzt im Wecker). */
    void oeffne(Intent i) {
        String seite = i == null ? null : i.getStringExtra("seite");
        if ("einstellungen".equals(seite)) einstellungen(0);
        else if ("schlafenszeit".equals(seite)) schlafenszeit(0);
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        titel.setBackgroundColor(Punkt.BG);
        toast.setBackgroundColor(Punkt.BG);
        if (modus == HAUPT) haupt();
        else if (modus == WECKER) wecker(liste.selected());
        else if (modus == GROSS) gross.weiter();
    }

    @Override protected void onPause() { super.onPause(); stoppeProbe(); h.removeCallbacks(gross.tick); }

    void zeige(int m) {
        if (modus == TON && m != TON) stoppeProbe();
        modus = m;
        liste.setVisibility(m == STELLEN || m == GROSS ? View.GONE : View.VISIBLE);
        stellen.setVisibility(m == STELLEN ? View.VISIBLE : View.GONE);
        gross.setVisibility(m == GROSS ? View.VISIBLE : View.GONE);
        titel.setVisibility(m == MENUE && titel.getText().length() > 0 ? View.VISIBLE : View.GONE);
        (m == STELLEN ? stellen : m == GROSS ? gross : (View) liste).requestFocus();
        if (m == GROSS) gross.weiter(); else h.removeCallbacks(gross.tick);
    }

    void melde(String s) {
        toast.setText(s);
        toast.setVisibility(View.VISIBLE);
        h.removeCallbacks(toastWeg);
        h.postDelayed(toastWeg, 3000);
    }

    static String zwei(long n) { return String.format(Locale.ROOT, "%02d", n); }

    static String hms(long ms) { long s = ms / 1000; return zwei(s / 3600) + ":" + zwei(s / 60 % 60) + ":" + zwei(s % 60); }

    void menue(String t, List<String> e, int sel, Wahl wa, Runnable zurueck) {
        List<Punkt.Item> it = new ArrayList<>();
        for (String s : e) it.add(new Punkt.Item(s));
        liste.set(it, sel);
        liste.hint = "";
        titel.setText(t == null ? "" : t);
        wahl = wa; menueZurueck = zurueck;
        zeige(MENUE);
    }

    /** Menue mit zweiter Zeile (Wert) je Eintrag; wa bekommt den tag (String) des Eintrags. */
    void menueMit(String t, List<Punkt.Item> it, int sel, Wahl wa, Runnable zurueck) {
        liste.set(it, sel);
        liste.hint = "";
        titel.setText(t == null ? "" : t);
        wahl = e -> { Punkt.Item x = liste.current(); if (x != null) wa.nimm((String) x.tag); };
        menueZurueck = zurueck;
        zeige(MENUE);
    }

    void frage(String t, Runnable ja, Runnable nein) {
        menue(t, Arrays.asList("Nein", "Ja"), 0, e -> ("Ja".equals(e) ? ja : nein).run(), nein);
    }

    long timerEnde() { return Plan.sp(this).getLong("timer", 0); }

    // ---------- Hauptliste (ClockMain) ----------

    void haupt() {
        List<Punkt.Item> it = new ArrayList<>();
        long jetzt = System.currentTimeMillis(), best = Long.MAX_VALUE;
        Plan.W naechster = null;
        for (Plan.W x : Plan.laden(this)) if (x.an) { long t = Plan.naechste(x, jetzt); if (t < best) { best = t; naechster = x; } }
        it.add(new Punkt.Item("Wecker", naechster == null ? "Kein Wecker an" : Plan.zeile(naechster), "wecker"));
        long ende = timerEnde();
        it.add(new Punkt.Item("Timer", ende > jetzt ? "läuft bis " + new SimpleDateFormat("HH:mm:ss", Locale.GERMANY).format(new Date(ende)) : null, "timer"));
        it.add(new Punkt.Item("Stoppuhr", gross.laeuft() ? "läuft" : null, "uhr"));
        it.add(new Punkt.Item("Schlafenszeit", Schlaf.an(this) ? "an · Mo–Fr " + Schlaf.hm(Schlaf.bett(this, false)) + "–" + Schlaf.hm(Schlaf.auf(this, false)) : "aus", "schlaf"));
        it.add(new Punkt.Item("Einstellungen", "Anschwellen, Vorwecken, Schlummern", "einst"));
        liste.set(it, selHaupt);
        liste.hint = "";
        zeige(HAUPT);
    }

    // ---------- Wecker (AlarmMain) ----------

    void wecker(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item("Alles löschen", null, "alle"));
        it.add(new Punkt.Item("Neu", null, "neu"));
        for (Plan.W x : Plan.laden(this))
            it.add(new Punkt.Item(Plan.zeile(x) + (x.an ? "" : " · aus"), x.an ? "an · klingelt " + Plan.bis(Plan.naechste(x, System.currentTimeMillis())) : "aus", x));
        liste.set(it, sel < 0 ? (it.size() > 2 ? 2 : 1) : sel);
        liste.hint = "";
        zeige(WECKER);
    }

    void zurWecker() {
        int sel = -1;
        List<Plan.W> l = Plan.laden(this);
        for (int i = 0; w != null && i < l.size(); i++) if (l.get(i).id == w.id) sel = i + 2;
        wecker(sel >= 0 ? sel : selWecker);
    }

    void sichern() {
        List<Plan.W> l = Plan.laden(this);
        boolean da = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == w.id) { l.set(i, w); da = true; }
        if (!da) l.add(w);
        Plan.speichern(this, l);
        Plan.planen(this);
    }

    void weckerMenue() {
        menue(Plan.zeile(w), Arrays.asList(w.an ? "Ausschalten" : "Anschalten", "Bearbeiten", "Löschen"), 0, e -> {
            if (e.equals("Bearbeiten")) bearbeiten(0);
            else if (e.equals("Löschen")) frage("Wecker löschen?", () -> {
                List<Plan.W> l = Plan.laden(this);
                for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == w.id) l.remove(i);
                Plan.speichern(this, l);
                Plan.planen(this);
                w = null;
                wecker(selWecker - 1);
            }, this::weckerMenue);
            else {
                w.an = !w.an;
                sichern();
                zurWecker();
                melde(w.an ? "Weckzeit: " + Plan.bis(Plan.naechste(w, System.currentTimeMillis())) : "Ausgeschaltet");
            }
        }, this::zurWecker);
    }

    void bearbeiten(int sel) {
        global = false;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item("Einstellen", String.format(Locale.ROOT, "%02d:%02d", w.h, w.m), "zeit"));
        it.add(new Punkt.Item("Wiederholungen ändern", Plan.tage(w.tage), "tage"));
        it.add(new Punkt.Item("Weckton", w.ton.isEmpty() ? "wie Standard" : tonName(w.ton), "ton"));
        optionenZeilen(it, w);
        menueMit(Plan.zeile(w), it, sel, e -> {
            if (e.equals("zeit")) stellen.start("Einstellen", new int[]{w.h, w.m}, new int[]{23, 59}, new String[]{"", ""}, 75, 1);
            else if (e.equals("tage")) wiederholung();
            else if (e.equals("ton")) { tonZurueck = () -> bearbeiten(2); toene(); }
            else { int s = liste.selected(); option(e, () -> bearbeiten(s)); }
        }, this::zurWecker);
    }

    // ---------- Anschwellen, Vorwecken, Schlummern, Vibration (je Wecker oder Standard) ----------

    static final String[] OPT = {"anschwellen", "vorwecken", "schlummer", "wiederholen", "vibration"};
    static final String[] OPT_NAME = {"Anschwellen", "Vorwecken", "Schlummern", "Schlummern höchstens", "Vibration"};

    static int[] werte(String o) {
        switch (o) {
            case "anschwellen": return Plan.ANSCHWELLEN;
            case "vorwecken": return Plan.VORWECKEN;
            case "schlummer": return Plan.SCHLUMMER;
            case "wiederholen": return Plan.WIEDERHOLEN;
            default: return new int[]{1, 0};
        }
    }

    static String wertText(String o, int v) {
        switch (o) {
            case "anschwellen": return v == 0 ? "aus · sofort laut" : v < 60 ? "über " + v + " s" : "über " + v / 60 + " Min.";
            case "vorwecken": return v == 0 ? "aus" : "leiser Gong " + v + " Min. vorher";
            case "schlummer": return v == 0 ? "aus" : v + " Min.";
            case "wiederholen": return v == 0 ? "unbegrenzt" : v + "×";
            default: return v == 1 ? "an" : "aus";
        }
    }

    static int hole(Plan.W x, String o) {
        switch (o) {
            case "anschwellen": return x.anschwellen;
            case "vorwecken": return x.vorwecken;
            case "schlummer": return x.schlummer;
            case "wiederholen": return x.wiederholen;
            default: return x.vibration;
        }
    }

    static void setze(Plan.W x, String o, int v) {
        switch (o) {
            case "anschwellen": x.anschwellen = v; break;
            case "vorwecken": x.vorwecken = v; break;
            case "schlummer": x.schlummer = v; break;
            case "wiederholen": x.wiederholen = v; break;
            default: x.vibration = v;
        }
    }

    Plan.W ziel() { return global ? std : w; }

    void zielSichern() {
        if (global) { Plan.standardSichern(this, std); Plan.planen(this); }
        else sichern();
    }

    void optionenZeilen(List<Punkt.Item> it, Plan.W x) {
        Plan.W s = global ? null : Plan.standard(this);
        for (int i = 0; i < OPT.length; i++) {
            int v = hole(x, OPT[i]);
            it.add(new Punkt.Item(OPT_NAME[i], v < 0 && s != null ? "wie Standard (" + wertText(OPT[i], hole(s, OPT[i])) + ")" : wertText(OPT[i], v), OPT[i]));
        }
    }

    /** Auswahlliste fuer eine Option; beim einzelnen Wecker zuerst „Wie Standard“. */
    void option(String o, Runnable zurueck) {
        int i = Arrays.asList(OPT).indexOf(o);
        if (i < 0) { zurueck.run(); return; }
        final int[] v = werte(o);
        final List<Integer> wahlWerte = new ArrayList<>();
        List<Punkt.Item> it = new ArrayList<>();
        int aktuell = hole(ziel(), o), sel = 0;
        if (!global) { wahlWerte.add(-1); it.add(new Punkt.Item("Wie Standard", wertText(o, hole(Plan.standard(this), o)), "w")); }
        for (int x : v) {
            if (x == aktuell) sel = it.size();
            wahlWerte.add(x);
            it.add(new Punkt.Item(wertText(o, x), null, "w"));
        }
        menueMit(OPT_NAME[i], it, sel, e -> {
            setze(ziel(), o, wahlWerte.get(liste.selected()));
            zielSichern();
            zurueck.run();
        }, zurueck);
    }

    // ---------- Einstellungen (Standard fuer alle Wecker) ----------

    void einstellungen(int sel) {
        global = true;
        std = Plan.standard(this);
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item("Weckton", std.ton.isEmpty() ? "Weckton des Systems" : tonName(std.ton), "ton"));
        optionenZeilen(it, std);
        it.add(new Punkt.Item("Guten Morgen", Schlaf.opt(this, Schlaf.GUTEN_MORGEN) ? "an · Wetter und Termine nach dem Wecker" : "aus", Schlaf.GUTEN_MORGEN));
        menueMit("Für alle Wecker", it, sel, e -> {
            if (e.equals("ton")) { tonZurueck = () -> einstellungen(0); toene(); }
            else if (e.equals(Schlaf.GUTEN_MORGEN)) { umschalten(e); einstellungen(liste.selected()); }
            else { int s = liste.selected(); option(e, () -> einstellungen(s)); }
        }, this::haupt);
    }

    void umschalten(String key) { Plan.sp(this).edit().putBoolean(key, !Schlaf.opt(this, key)).apply(); }

    // ---------- Schlafenszeit ----------

    void schlafenszeit(int sel) {
        SharedPreferences sp = Plan.sp(this);
        boolean an = Schlaf.an(this);
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item("Schlafenszeit", an ? "an · Nicht stören in der Nacht" : "aus", Schlaf.AN));
        it.add(new Punkt.Item("Mo–Fr", "Bett " + Schlaf.hm(Schlaf.bett(this, false)) + " · Aufwachen " + Schlaf.hm(Schlaf.auf(this, false)), "wt"));
        it.add(new Punkt.Item("Sa–So", "Bett " + Schlaf.hm(Schlaf.bett(this, true)) + " · Aufwachen " + Schlaf.hm(Schlaf.auf(this, true)), "we"));
        it.add(new Punkt.Item("Wecker zur Aufwachzeit", Schlaf.opt(this, Schlaf.WECKEN) ? "an · mit den Standard-Einstellungen" : "aus · nur Nicht stören endet", Schlaf.WECKEN));
        it.add(new Punkt.Item("Erinnerung", Schlaf.opt(this, Schlaf.VORHER) ? "an · 30 Min. vor dem Zubettgehen" : "aus", Schlaf.VORHER));
        it.add(new Punkt.Item("WLAN und Daten aus", Schlaf.opt(this, Schlaf.FUNK) ? "an · über den Ruhemodus des Helfers" : "aus", Schlaf.FUNK));
        it.add(new Punkt.Item("Bildschirm dunkel, warm", Schlaf.opt(this, Schlaf.DIMMEN) ? "an · über den Helfer" : "aus", Schlaf.DIMMEN));
        int e = sp.getInt(Schlaf.EINSCHLAFEN, 0);
        it.add(new Punkt.Item("Einschlafen mit …", e == 0 ? "nicht anbieten" : Schlaf.EINSCHLAFEN_NAME[e] + " · aus nach " + sp.getInt(Schlaf.EINSCHLAFEN_MIN, 30) + " Min.", Schlaf.EINSCHLAFEN));
        if (e > 0) it.add(new Punkt.Item("Einschlaf-Timer", sp.getInt(Schlaf.EINSCHLAFEN_MIN, 30) + " Min.", Schlaf.EINSCHLAFEN_MIN));
        menueMit("Schlafenszeit", it, sel, x -> {
            int s = liste.selected();
            if (x.equals("wt") || x.equals("we")) { schlafZeiten(x.equals("we"), 0); return; }
            if (x.equals(Schlaf.AN)) sp.edit().putBoolean(Schlaf.AN, !an).apply();
            else if (x.equals(Schlaf.EINSCHLAFEN)) sp.edit().putInt(Schlaf.EINSCHLAFEN, (e + 1) % Schlaf.EINSCHLAFEN_NAME.length).apply();
            else if (x.equals(Schlaf.EINSCHLAFEN_MIN)) {
                int[] m = Schlaf.EINSCHLAFEN_MINUTEN;
                int j = Arrays.binarySearch(m, sp.getInt(Schlaf.EINSCHLAFEN_MIN, 30));
                sp.edit().putInt(Schlaf.EINSCHLAFEN_MIN, m[(j < 0 ? 0 : j + 1) % m.length]).apply();
            } else umschalten(x);
            Plan.planen(this);
            schlafenszeit(s);
            if (x.equals(Schlaf.AN) && !an) {
                boolean darf = ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).isNotificationPolicyAccessGranted();
                melde(darf ? "Schlafenszeit ab " + Schlaf.hm(Schlaf.bett(this, Schlaf.istWochenendNacht(this)))
                    : "Nicht stören ist nicht erlaubt (Einrichtung am Rechner)");
            }
        }, this::haupt);
    }

    void schlafZeiten(boolean we, int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item("Zubettgehen", Schlaf.hm(Schlaf.bett(this, we)), "bett"));
        it.add(new Punkt.Item("Aufwachen", Schlaf.hm(Schlaf.auf(this, we)), "auf"));
        menueMit(we ? "Sa–So" : "Mo–Fr", it, sel, x -> {
            int v = x.equals("bett") ? Schlaf.bett(this, we) : Schlaf.auf(this, we);
            int zweck = (x.equals("bett") ? 3 : 4) + (we ? 2 : 0);
            stellen.start(x.equals("bett") ? "Zubettgehen" : "Aufwachen", new int[]{v / 60, v % 60}, new int[]{23, 59}, new String[]{"", ""}, 75, zweck);
        }, () -> schlafenszeit(we ? 2 : 1));
    }

    static final String[] SCHLAF_KEY = {Schlaf.WT_BETT, Schlaf.WT_AUF, Schlaf.WE_BETT, Schlaf.WE_AUF};

    void wiederholung() {
        int t = w.tage, sel = t == 0 ? 0 : t == 0x7f ? 1 : t == 0x1f ? 2 : t == 0x60 ? 3 : 4;
        menue("Wiederholungen ändern", Arrays.asList("Einmal", "Jeden Tag", "Wochentage", "Wochenende", "Tage bestimmen"), sel, e -> {
            if (e.equals("Tage bestimmen")) { tage(0); return; }
            w.tage = e.equals("Einmal") ? 0 : e.equals("Jeden Tag") ? 0x7f : e.equals("Wochentage") ? 0x1f : 0x60;
            sichern();
            bearbeiten(1);
        }, () -> bearbeiten(1));
    }

    /** Tage bestimmen: Einstellen oben, darunter die Tage mit Haken (wie AlarmDefineDay). */
    void tage(int sel) {
        List<String> e = new ArrayList<>();
        e.add("Einstellen");
        for (int i = 0; i < 7; i++) e.add(((w.tage & (1 << i)) != 0 ? "✓ " : "    ") + TAGE_LANG[i]);
        menue("Tage bestimmen", e, sel, x -> {
            int i = liste.selected() - 1;
            if (i < 0) { sichern(); bearbeiten(1); return; }
            w.tage ^= 1 << i;
            tage(i + 1);
        }, () -> { sichern(); bearbeiten(1); });
    }

    static String tonName(String pfad) {
        if (pfad == null || pfad.isEmpty()) return "Standard";
        String n = new File(pfad).getName();
        int p = n.lastIndexOf('.');
        return (p > 0 ? n.substring(0, p) : n).replace('_', ' ');
    }

    void toene() {
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item("Standard", global ? "Weckton des Systems" : "wie in den Einstellungen", ""));
        int sel = 0;
        String aktuell = ziel().ton;
        for (String[] o : ORDNER) {
            File[] f = new File("/system/media/audio/" + o[0]).listFiles();
            if (f == null) continue;
            Arrays.sort(f);
            for (File x : f) {
                if (!x.isFile()) continue;
                if (x.getPath().equals(aktuell)) sel = it.size();
                it.add(new Punkt.Item(tonName(x.getPath()), o[1], x.getPath()));
            }
        }
        liste.set(it, sel);
        liste.hint = "";
        zeige(TON);
        probe();
    }

    void probe() {
        stoppeProbe();
        Punkt.Item it = liste.current();
        if (it == null || ((String) it.tag).isEmpty()) return;
        try {
            probe = new MediaPlayer();
            probe.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            probe.setDataSource((String) it.tag);
            probe.prepare();
            probe.start();
        } catch (Exception e) { stoppeProbe(); }
    }

    void stoppeProbe() { if (probe != null) { try { probe.release(); } catch (Exception ignored) { } probe = null; } }

    /** Ergebnis von „Zeit stellen“. zweck 0 = neuer Wecker, 1 = Wecker einstellen, 2 = Timer. */
    void gestellt(int zweck, int[] v) {
        if (zweck >= 3) { // Schlafenszeit: 3/4 Mo–Fr Bett/Auf, 5/6 Sa–So
            Plan.sp(this).edit().putInt(SCHLAF_KEY[zweck - 3], v[0] * 60 + v[1]).apply();
            Plan.planen(this);
            schlafZeiten(zweck >= 5, zweck % 2 == 1 ? 0 : 1);
            return;
        }
        if (zweck == 2) {
            long ms = (v[0] * 3600L + v[1] * 60L + v[2]) * 1000;
            if (ms == 0) { haupt(); return; }
            Plan.sp(this).edit().putLong("timerDauer", ms).putLong("timer", System.currentTimeMillis() + ms).apply();
            Plan.planen(this);
            uhrZeigen = false;
            zeige(GROSS);
            return;
        }
        w.h = v[0]; w.m = v[1];
        if (zweck == 0) w.an = true;
        sichern();
        if (zweck == 0) { zurWecker(); melde("Weckzeit: " + String.format(Locale.ROOT, "%02d:%02d", w.h, w.m) + ", " + Plan.bis(Plan.naechste(w, System.currentTimeMillis()))); }
        else bearbeiten(0);
    }

    void stellenAbbrechen(int zweck) {
        if (zweck >= 3) schlafZeiten(zweck >= 5, zweck % 2 == 1 ? 0 : 1);
        else if (zweck == 1) bearbeiten(0); else if (zweck == 0) zurWecker(); else haupt();
    }

    // ---------- Tasten ----------

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (modus == STELLEN) return stellen.taste(c) || super.onKeyDown(c, e);
        if (modus == GROSS) return gross.taste(c) || super.onKeyDown(c, e);
        Punkt.Item it = liste.current();
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                if (liste.move(c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1) && modus == TON) probe();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (modus == HAUPT) return super.onKeyDown(c, e);
                if (modus == WECKER) haupt();
                else if (modus == MENUE) menueZurueck.run();
                else if (modus == TON) tonZurueck.run();
                return true;
            case KeyEvent.KEYCODE_POUND: // Abkuerzung: neuer Wecker
                if (modus == WECKER || modus == HAUPT) neu();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (it == null) return true;
                if (modus == MENUE) wahl.nimm(it.text);
                else if (modus == TON) { ziel().ton = (String) it.tag; zielSichern(); tonZurueck.run(); }
                else if (modus == HAUPT) {
                    selHaupt = liste.selected();
                    if ("wecker".equals(it.tag)) wecker(-1);
                    else if ("timer".equals(it.tag)) {
                        if (timerEnde() > System.currentTimeMillis()) { uhrZeigen = false; zeige(GROSS); }
                        else { long d = Plan.sp(this).getLong("timerDauer", 300000) / 1000; stellen.start("Timer", new int[]{(int) (d / 3600), (int) (d / 60 % 60), (int) (d % 60)}, new int[]{23, 59, 59}, new String[]{"Std.", "Min.", "Sek."}, 77, 2); }
                    } else if ("schlaf".equals(it.tag)) schlafenszeit(0);
                    else if ("einst".equals(it.tag)) einstellungen(0);
                    else { uhrZeigen = true; zeige(GROSS); }
                } else if (modus == WECKER) {
                    selWecker = liste.selected();
                    if ("alle".equals(it.tag)) {
                        if (Plan.laden(this).isEmpty()) return true;
                        frage("Alle Alarme löschen?", () -> { Plan.speichern(this, new ArrayList<Plan.W>()); Plan.planen(this); w = null; wecker(1); }, () -> wecker(selWecker));
                    } else if ("neu".equals(it.tag)) neu();
                    else { w = (Plan.W) it.tag; weckerMenue(); }
                }
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    void neu() {
        w = new Plan.W();
        w.id = Plan.neueId(this);
        w.h = 7;
        stellen.start("Neu", new int[]{7, 0}, new int[]{23, 59}, new String[]{"", ""}, 75, 0);
    }

    // ---------- Zeit stellen (AlarmActivityMP02 / TimerActivity) ----------

    /** Zahlenfelder (Std:Min bzw. Std:Min:Sek) gross; hoch/runter oder zwei Ziffern je Feld; Punkt = weiter. */
    final class Stellen extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] wert = new int[2], max = new int[2];
        String[] namen = new String[2];
        int feld, getippt, zweck, groesse;
        String kopf = "";

        Stellen(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void start(String t, int[] v, int[] m, String[] n, int px, int z) {
            kopf = t; wert = v; max = m; namen = n; groesse = px; zweck = z; feld = 0; getippt = 0;
            zeige(STELLEN);
            invalidate();
        }

        boolean taste(int c) {
            if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) {
                int d = c - KeyEvent.KEYCODE_0;
                wert[feld] = getippt == 0 ? Math.min(d, max[feld]) : Math.min(max[feld], wert[feld] * 10 + d);
                getippt++;
                if ((getippt >= 2 || wert[feld] * 10 > max[feld]) && feld < wert.length - 1) { feld++; getippt = 0; }
                else if (getippt >= 2) getippt = 0;
            } else if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) {
                int n = max[feld] + 1;
                wert[feld] = (wert[feld] + (c == KeyEvent.KEYCODE_DPAD_UP ? 1 : n - 1)) % n;
                getippt = 0;
            } else if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (feld < wert.length - 1) { feld++; getippt = 0; }
                else { gestellt(zweck, wert); return true; }
            } else if (c == KeyEvent.KEYCODE_BACK) {
                if (feld > 0) { feld--; getippt = 0; }
                else { stellenAbbrechen(zweck); return true; }
            } else return false;
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            c.drawText(kopf, Punkt.ROW_X, 36 * k, p);
            float g = groesse * k;
            p.setTextSize(g);
            StringBuilder alles = new StringBuilder();
            for (int i = 0; i < wert.length; i++) alles.append(i > 0 ? ":" : "").append(zwei(wert[i]));
            while (p.measureText(alles.toString()) > getWidth() - 10 && g > 30) { g -= 3; p.setTextSize(g); }
            float x = Punkt.FOCUS_X, y = getHeight() / 2f + g * 0.35f;
            for (int i = 0; i < wert.length; i++) {
                if (i > 0) { p.setTextSize(g); p.setColor(Punkt.DIM); c.drawText(":", x, y, p); x += p.measureText(":"); }
                String s = zwei(wert[i]);
                p.setTextSize(g);
                float sw = p.measureText(s);
                p.setColor(i == feld ? Punkt.FG : Punkt.DIM);
                c.drawText(s, x, y, p);
                if (i == feld) c.drawRect(x, y + 8 * k, x + sw, y + 11 * k, p);
                if (!namen[i].isEmpty()) {
                    p.setTextSize(Punkt.ROW_T * k);
                    c.drawText(namen[i], x + (sw - p.measureText(namen[i])) / 2, y - g * 0.8f, p);
                }
                x += sw;
            }
            p.setTextSize(15 * k); p.setColor(Punkt.DIM);
            c.drawText(Punkt.fit(p, "hoch/runter oder Ziffern · Punkt weiter", getWidth() - 10), 5, getHeight() - 5 * k, p);
        }
    }

    // ---------- Laufender Timer / Stoppuhr (TimerOngoingActivity / StopwatchActivity) ----------

    /** Grosse Zeit (77 px, HH:MM:SS); zeichnet einmal je Sekunde, nur solange sichtbar. */
    final class Gross extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Runnable tick = new Runnable() {
            @Override public void run() {
                invalidate();
                if (modus != GROSS) return;
                if (!uhrZeigen && timerEnde() <= System.currentTimeMillis()) { haupt(); return; } // der Alarm uebernimmt
                if (uhrZeigen && !laeuft()) return;
                long ms = uhrZeigen ? zeit() : timerEnde() - System.currentTimeMillis();
                h.postDelayed(this, 1000 - ms % 1000 + 5);
            }
        };

        Gross(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        long basis() { return Plan.sp(getContext()).getLong("uhrBasis", 0); }
        long summe() { return Plan.sp(getContext()).getLong("uhrSumme", 0); }
        boolean laeuft() { long b = basis(); return b > 0 && b <= SystemClock.elapsedRealtime(); }
        long zeit() { return summe() + (laeuft() ? SystemClock.elapsedRealtime() - basis() : 0); }

        void weiter() { h.removeCallbacks(tick); h.post(tick); }

        boolean taste(int c) {
            if (c == KeyEvent.KEYCODE_BACK) { haupt(); return true; }
            if (!uhrZeigen) {
                if (c != KeyEvent.KEYCODE_DPAD_CENTER && c != KeyEvent.KEYCODE_ENTER) return false;
                menue("Timer", Arrays.asList("Zurücksetzen", "Abbrechen"), 0, e -> {
                    if (e.equals("Zurücksetzen")) { Plan.sp(MainActivity.this).edit().putLong("timer", 0).apply(); Plan.planen(MainActivity.this); haupt(); }
                    else zeige(GROSS);
                }, () -> zeige(GROSS));
                return true;
            }
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (laeuft()) Plan.sp(getContext()).edit().putLong("uhrSumme", zeit()).putLong("uhrBasis", 0).apply();
                else Plan.sp(getContext()).edit().putLong("uhrBasis", SystemClock.elapsedRealtime()).apply();
                weiter();
            } else if (c == KeyEvent.KEYCODE_0) {
                if (!laeuft()) Plan.sp(getContext()).edit().putLong("uhrSumme", 0).apply();
                invalidate();
            } else return false;
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            c.drawText(uhrZeigen ? "Stoppuhr" : "Timer", Punkt.ROW_X, 36 * k, p);
            String t = hms(uhrZeigen ? zeit() : Math.max(0, timerEnde() - System.currentTimeMillis() + 999));
            float g = 77 * k;
            p.setTextSize(g);
            while (p.measureText(t) > getWidth() - 10 && g > 30) { g -= 3; p.setTextSize(g); }
            p.setColor(Punkt.FG);
            c.drawText(t, Punkt.FOCUS_X, getHeight() / 2f + g * 0.35f, p);
            p.setTextSize(Punkt.ROW_T * k); p.setColor(Punkt.DIM);
            String unten = uhrZeigen ? (laeuft() ? "Punkt: Anhalten" : "Punkt: Starten · 0: Zurücksetzen") : "Punkt: Zurücksetzen";
            c.drawText(Punkt.fit(p, unten, getWidth() - Punkt.ROW_X - 5), Punkt.ROW_X, getHeight() - 12 * k, p);
        }
    }
}
