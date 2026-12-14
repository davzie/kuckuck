package de.schlenstedt.mp02.helfer;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.List;

/**
 * Einstellungen des Helfers im Stil des Punkt-Menues. Punkt schaltet die markierte Zeile um.
 * Oben das Haeufige (Bildschirm, Ruhe), dann zwei Unterseiten „Telefonieren“ und „Weitere“; Zurueck fuehrt hoch.
 * Gespeichert wird sofort; der Dienst liest die Werte bei jedem Ereignis neu.
 */
public class Einstellungen extends Activity {
    static final String RUHE_FAV = "ruhe_nur_favoriten", VORWECKER = "vorwecker", OHR = "ohr", LADEN = "ladehinweis", HELL_AUTO = "hell_auto", LAUT_PFEILE = "laut_pfeile";

    static SharedPreferences p(Context c) { return c.getSharedPreferences("einst", Context.MODE_PRIVATE); }
    static boolean get(Context c, String k) { return p(c).getBoolean(k, !k.equals(RUHE_FAV) && !k.equals(HELL_AUTO) && !k.equals(Annehmen.HEBEN) && !k.equals(LAUT_PFEILE) && !k.equals(Sensorruhe.KEY)); } // Sensorruhe ab Werk aus: der Startbildschirm ist jetzt selbst repariert

    Punkt.Liste liste;
    static final int HAUPT = 0, TELEFON = 1, WEITERE = 2, KUERZEL = 3, TASTEN = 4;
    int seite = HAUPT, merk, bereich, merkBereich;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        setContentView(liste);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); fill(liste.selected()); }

    void fill(int sel) {
        List<Punkt.Item> it = new ArrayList<>();
        String[] wm = {"aus", "immer", "abends und nachts"}, ws = {"leicht", "mittel", "stark"};
        if (seite == HAUPT) {
            it.add(new Punkt.Item("Helligkeit", hell() + " von 5" + (get(this, HELL_AUTO) ? " · nachts dunkler" : ""), "hell"));
            it.add(new Punkt.Item("Farben", Farbe.NAME[Farbe.modus(this)], "farbe"));
            it.add(new Punkt.Item("Warmes Licht", wm[Warm.modus(this)], Warm.MODUS));
            it.add(new Punkt.Item("Bildschirm aus nach", zeit() / 1000 + " Sekunden", "zeit"));
            it.add(new Punkt.Item("Lautlos im Statusmenü", sys("vibrate_when_ringing", 0) == 1 ? "mit Vibration" : "ganz still, ohne Vibration", "lautlos"));
            it.add(new Punkt.Item("Ruhemodus", Ruhe.on(this) ? "an · Daten, WLAN, Bluetooth aus" : "aus", "ruhe"));
            android.app.AlarmManager.AlarmClockInfo next = ((android.app.AlarmManager) getSystemService(ALARM_SERVICE)).getNextAlarmClock();
            // nur fuer Punkts Uhr: unser eigener Wecker kennt „Ausschalten“ im Menue des Weckers
            boolean punktUhr = next != null && next.getShowIntent() != null && "com.android.deskclock".equals(next.getShowIntent().getCreatorPackage());
            if (punktUhr && next.getTriggerTime() - System.currentTimeMillis() < 24 * 3600000L)
                it.add(new Punkt.Item("Nächsten Wecker auslassen", new java.text.SimpleDateFormat("EEEE, HH:mm", java.util.Locale.GERMANY).format(new java.util.Date(next.getTriggerTime())) + " Uhr", "wecker"));
            it.add(new Punkt.Item("Telefonieren", "Annehmen, Ohr, Ruhemodus", "s1"));
            it.add(new Punkt.Item("Weitere", "Wecken, Laden, Töne, SMS sichern", "s2"));
            it.add(new Punkt.Item("Tastenkürzel", "Anleitung für alle Apps", "s3"));
            it.add(new Punkt.Item("Tastenhilfe", Punkt.hinweiseAn(this) ? "an · Tastenhinweise unten in allen Apps" : "aus", "hilfe"));
        } else if (seite == KUERZEL) {
            for (int i = 0; i < Kuerzel.BEREICH.length; i++) it.add(new Punkt.Item(Kuerzel.BEREICH[i], null, "b" + i));
        } else if (seite == TASTEN) {
            for (String[] t : Kuerzel.TASTEN[bereich]) it.add(new Punkt.Item(t[0], t[1], "info"));
        } else if (seite == TELEFON) {
            it.add(new Punkt.Item("Im Ruhemodus klingeln", get(this, RUHE_FAV) ? "nur Favoriten und Wiederholer" : "alle Anrufe und SMS", RUHE_FAV));
            it.add(new Punkt.Item("Hochheben = annehmen", get(this, Annehmen.HEBEN) ? "an · ans Ohr führen" : "aus", Annehmen.HEBEN));
            it.add(new Punkt.Item("Hoch/runter im Gespräch", get(this, LAUT_PFEILE) ? "Lautstärke" : "wie bei Punkt", LAUT_PFEILE));
            it.add(new Punkt.Item("Bildschirm am Ohr", get(this, OHR) ? "an · aus beim Telefonieren" : "aus", OHR));
        } else {
            it.add(new Punkt.Item("Helligkeit nach Tageszeit", get(this, HELL_AUTO) ? "an · abends und nachts dunkler" : "aus", HELL_AUTO));
            if (Warm.modus(this) != 0) it.add(new Punkt.Item("Wärme", ws[Warm.staerke(this)], Warm.STAERKE));
            it.add(new Punkt.Item("Sanft wecken", "jetzt in der App Wecker › Einstellungen", "wecker_einst"));
            it.add(new Punkt.Item("Schlafenszeit", "in der App Wecker · Nicht stören nachts", "wecker_schlaf"));
            it.add(new Punkt.Item("Hinweis beim Laden", get(this, LADEN) ? "an · bei 80 % abstecken" : "aus", LADEN));
            it.add(new Punkt.Item("Menütöne", sys("sound_effects_enabled", 1) == 1 ? "an · bei Lautlos ohnehin still" : "aus", "menuton"));
            it.add(new Punkt.Item("Sperrtöne", sys("lockscreen_sounds_enabled", 1) == 1 ? "an" : "aus", "sperrton"));
            it.add(new Punkt.Item("Sensor Startbildschirm", get(this, Sensorruhe.KEY) ? "gesperrt" : "normal (Startbildschirm repariert)", Sensorruhe.KEY));
            it.add(new Punkt.Item("SMS sichern", "als Tabelle in Download · für andere Apps lesbar", "sms"));
        }
        liste.set(it, Math.max(0, Math.min(sel, it.size() - 1)));
        liste.hint = seite == KUERZEL ? "Punkt öffnet" : seite == TELEFON ? "Annehmen-Taste lang = laut annehmen" : ""; // nur Tastenhinweise
        liste.invalidate();
    }

    /** Stufe 1 ist dunkler als Punkt erlaubt (braucht das Framework-Overlay, sonst greift Punkts Minimum). */
    static final int[] HELL = Hell.STUFE;

    int hell() { return Hell.stufe(this); }

    /** Von Hand gewaehlte Stufe gilt bei „Nach Tageszeit“ als Tagesstufe. */
    void hell(int d) {
        int s = Math.max(1, Math.min(HELL.length, hell() + d));
        Hell.setze(this, s);
        if (!get(this, HELL_AUTO) || Hell.istTag()) p(this).edit().putInt("hell_tag", s).apply();
        if (hell() != s) liste.status("Darf Helligkeit nicht ändern");
    }

    /** Bildschirmzeit direkt setzen (Punkts eigene Einstellung zeigt bei manchen Werten falsch „Nie“). Kurz spart Akku. */
    static final int[] ZEIT = {15000, 30000, 60000, 120000};

    int zeit() { return sys(android.provider.Settings.System.SCREEN_OFF_TIMEOUT, 30000); }

    void zeit(int d) {
        int i = 0;
        for (int j = 0; j < ZEIT.length; j++) if (ZEIT[j] <= zeit()) i = j;
        putSys(android.provider.Settings.System.SCREEN_OFF_TIMEOUT, ZEIT[(i + d) % ZEIT.length]);
    }

    int sys(String k, int def) { return android.provider.Settings.System.getInt(getContentResolver(), k, def); }

    void putSys(String k, int v) {
        try { android.provider.Settings.System.putInt(getContentResolver(), k, v); } catch (Exception ex) { liste.status("Keine Berechtigung"); }
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        Punkt.Item cur = liste.current();
        if ((c == KeyEvent.KEYCODE_DPAD_LEFT || c == KeyEvent.KEYCODE_DPAD_RIGHT) && cur != null && "hell".equals(cur.tag)) {
            hell(c == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            fill(liste.selected());
            return true;
        }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: {
                Punkt.Item it = liste.current();
                if (it == null) return true;
                String k = (String) it.tag;
                if (k.equals("info")) return true;
                if (k.equals("s3")) { merk = liste.selected(); seite = KUERZEL; fill(0); return true; }
                if (k.startsWith("b") && seite == KUERZEL) { merkBereich = liste.selected(); bereich = Integer.parseInt(k.substring(1)); seite = TASTEN; fill(0); liste.status(Kuerzel.BEREICH[bereich]); return true; }
                if (k.equals("s1") || k.equals("s2")) { merk = liste.selected(); seite = k.equals("s1") ? TELEFON : WEITERE; fill(0); return true; }
                if (k.equals("sms")) {
                    liste.status("Sichere …");
                    new Thread(() -> {
                        int n = SmsSichern.run(this);
                        runOnUiThread(() -> liste.status(n < 0 ? "Sichern nicht möglich" : n + " SMS in Download gesichert (für alle Apps lesbar)"));
                    }).start();
                    return true;
                }
                if (k.equals("wecker")) {
                    // Punkt-Uhr: naechsten Wecker einmal ueberspringen; Wiederholung bleibt bestehen
                    try {
                        startActivity(new android.content.Intent(android.provider.AlarmClock.ACTION_DISMISS_ALARM)
                            .putExtra(android.provider.AlarmClock.EXTRA_ALARM_SEARCH_MODE, android.provider.AlarmClock.ALARM_SEARCH_MODE_NEXT)
                            .setPackage("com.android.deskclock"));
                        Ruhe.buzz(this, new long[]{0, 60, 90, 60});
                    } catch (Exception ex) { liste.status("Uhr nicht erreichbar"); }
                    liste.postDelayed(() -> fill(liste.selected()), 800);
                    return true;
                }
                if (k.equals("wecker_einst") || k.equals("wecker_schlaf")) {
                    // „Sanft wecken“ (Vorwecken) und Schlafenszeit wohnen im Wecker: dorthin springen
                    try {
                        startActivity(new android.content.Intent().setComponent(new android.content.ComponentName("de.schlenstedt.mp02.wecker", "de.schlenstedt.mp02.wecker.MainActivity"))
                            .putExtra("seite", k.equals("wecker_einst") ? "einstellungen" : "schlafenszeit").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception ex) { liste.status("Wecker nicht installiert"); }
                    return true;
                }
                if (k.equals("zeit")) zeit(1);
                else if (k.equals("lautlos")) putSys("vibrate_when_ringing", sys("vibrate_when_ringing", 0) == 1 ? 0 : 1);
                else if (k.equals("farbe")) {
                    if (Farbe.setze(this, (Farbe.modus(this) + 1) % 3)) { Punkt.fenster(this); liste.invalidate(); }
                    else liste.status("Keine Berechtigung");
                }
                else if (k.equals("hilfe")) { try { android.provider.Settings.Global.putInt(getContentResolver(), Punkt.HINWEISE, Punkt.hinweiseAn(this) ? 0 : 1); } catch (SecurityException se) { liste.status("Keine Berechtigung"); } }
                else if (k.equals("menuton")) putSys("sound_effects_enabled", sys("sound_effects_enabled", 1) == 1 ? 0 : 1);
                else if (k.equals("sperrton")) putSys("lockscreen_sounds_enabled", sys("lockscreen_sounds_enabled", 1) == 1 ? 0 : 1);
                else if (k.equals("hell")) hell(hell() == HELL.length ? -(HELL.length - 1) : 1); // Punkt: reihum
                else if (k.equals("ruhe")) Ruhe.toggle(this);
                else if (k.equals(Warm.MODUS) || k.equals(Warm.STAERKE)) {
                    p(this).edit().putInt(k, ((k.equals(Warm.MODUS) ? Warm.modus(this) : Warm.staerke(this)) + 1) % 3).apply();
                    Warm.auto(this);
                }
                else {
                    p(this).edit().putBoolean(k, !get(this, k)).apply();
                    if (k.equals(VORWECKER)) Vorwecker.plan(this);
                    if (k.equals(Sensorruhe.KEY)) Sensorruhe.apply(this);
                    if (k.equals(RUHE_FAV) && Ruhe.on(this)) Ruhe.filter(this, true); // sofort wirksam
                    if (k.equals(HELL_AUTO)) { if (get(this, HELL_AUTO)) { p(this).edit().putInt("hell_tag", hell()).apply(); Hell.auto(this); } }
                }
                fill(liste.selected());
                return true;
            }
            case KeyEvent.KEYCODE_BACK:
                if (seite == TASTEN) { seite = KUERZEL; fill(merkBereich); return true; }
                if (seite != HAUPT) { seite = HAUPT; fill(merk); return true; }
                return super.onKeyDown(c, e);
            default: return super.onKeyDown(c, e);
        }
    }
}
