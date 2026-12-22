package de.schlenstedt.mp02.wecker;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Klingeln auf ganzem Bildschirm, auch gesperrt. Je Wecker (oder Standard): Anschwellen ueber 15 s bis 2 min oder sofort laut,
 * Schlummern 5–15 min mit Hoechstzahl, Vibration. Wahl wie im Original: Schlummern / Stopp; Zurueck oder 0 = sofort aus.
 * Nach 10 Minuten hoert es von selbst auf. Nach dem Wecken am Morgen folgt „Guten Morgen“.
 */
public class Alarm extends Activity {
    static final long HOECHSTENS = 10 * 60000L;
    final Handler h = new Handler();
    MediaPlayer mp;
    long start, rampe;
    String art, ton;
    Anzeige anzeige;
    int gewaehlt, id;
    Plan.W einst; // wirksame Einstellungen dieses Weckers
    boolean darfSchlummern;
    boolean erledigt; // Schlummern/Stopp gewaehlt: Verlassen des Bildschirms bedeutet nichts mehr

    final Runnable tick = new Runnable() {
        @Override public void run() {
            long t = SystemClock.elapsedRealtime() - start;
            if (t > HOECHSTENS) { aus(); return; }
            float v = rampe <= 0 ? 1f : Math.min(1f, 0.05f + 0.95f * t / rampe);
            if (mp != null) try { mp.setVolume(v, v); } catch (Exception ignored) { }
            anzeige.invalidate();
            h.postDelayed(this, t < rampe ? 1000 : 15000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);   // reicht auf dem MP02 allein nicht: steht deshalb auch im Manifest und als Fenstermerkmal
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        Punkt.fenster(this);
        anzeige = new Anzeige(this);
        setContentView(anzeige);
        anzeige.requestFocus();
        ausloesen(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); ausloesen(i); }

    void ausloesen(Intent i) {
        gewaehlt = 0;
        erledigt = false;
        zuTaste = 0;
        h.removeCallbacks(zu);
        art = i.getStringExtra("art");
        if (art == null) art = "wecker";
        ton = i.getStringExtra("ton");
        id = i.getIntExtra("id", -1);
        einst = Plan.wirksam(this, id);
        android.content.SharedPreferences sp = Plan.sp(this);
        long sch = sp.getLong("schlummer", 0);
        boolean ausSchlummer = sch > 0 && sch <= System.currentTimeMillis() + 60000;
        if (ausSchlummer) sp.edit().remove("schlummer").apply();
        else if (!"timer".equals(art)) sp.edit().putInt("schlummerZahl", 0).apply();
        if ("timer".equals(art)) { sp.edit().putLong("timer", 0).apply(); einst.anschwellen = 30; einst.vibration = 1; einst.schlummer = 0; }
        else if (id >= 0) { // einmaliger Wecker: nach dem Klingeln aus
            List<Plan.W> l = Plan.laden(this);
            for (Plan.W w : l) if (w.id == id && w.tage == 0) w.an = false;
            Plan.speichern(this, l);
        }
        int zahl = sp.getInt("schlummerZahl", 0);
        darfSchlummern = einst.schlummer > 0 && (einst.wiederholen == 0 || zahl < einst.wiederholen);
        rampe = einst.anschwellen * 1000L;
        Plan.planen(this);
        if (mp == null) spielen();
        vibrieren(einst.vibration == 1);
        start = SystemClock.elapsedRealtime();
        h.removeCallbacks(tick);
        h.post(tick);
    }

    void spielen() {
        Uri[] wahl = {
            ton == null || ton.isEmpty() ? null : Uri.fromFile(new File(ton)),
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)};
        for (Uri u : wahl) {
            if (u == null) continue;
            try {
                mp = new MediaPlayer();
                mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                mp.setDataSource(this, u);
                // CPU wach halten, solange es klingelt – auch wenn der Bildschirm (z. B. hinter der Sperre) nicht angeht;
                // endet mit release() in still(), spaetestens nach 10 Minuten (HOECHSTENS)
                mp.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK);
                mp.setLooping(true);
                mp.setVolume(0.05f, 0.05f);
                mp.prepare();
                mp.start();
                return;
            } catch (Exception e) { if (mp != null) mp.release(); mp = null; }
        }
    }

    void vibrieren(boolean an) {
        android.os.Vibrator v = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (v == null) return;
        if (an) v.vibrate(android.os.VibrationEffect.createWaveform(new long[]{0, 600, 900}, 0),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        else v.cancel();
    }

    void still() {
        h.removeCallbacks(tick);
        vibrieren(false);
        if (mp != null) { try { mp.stop(); } catch (Exception ignored) { } mp.release(); mp = null; }
    }

    void aus() {
        erledigt = true;
        still();
        Plan.sp(this).edit().putInt("schlummerZahl", 0).apply();
        // Morgens nach dem Wecker: „Guten Morgen“ (abschaltbar in der Schlafenszeit)
        int stunde = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        if (!"timer".equals(art) && stunde >= 3 && stunde < 12 && Schlaf.opt(this, Schlaf.GUTEN_MORGEN))
            try { startActivity(new Intent(this, GutenMorgen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        finish();
    }

    void schlummern() {
        erledigt = true;
        still();
        android.content.SharedPreferences sp = Plan.sp(this);
        sp.edit().putLong("schlummer", System.currentTimeMillis() + einst.schlummer * 60000L).putInt("schlummerId", id)
            .putString("schlummerArt", art).putInt("schlummerZahl", sp.getInt("schlummerZahl", 0) + 1).apply();
        Plan.planen(this);
        finish();
    }

    @Override protected void onDestroy() { still(); super.onDestroy(); }

    /**
     * Start-Taste (Home) waehrend es klingelt: Der Bildschirm waere weg und nicht mehr erreichbar (eigene Aufgabe, nicht in
     * der Uebersicht), es wuerde 10 Minuten weiterklingeln. Darum wie eine Wahl behandeln: schlummern, wenn erlaubt, sonst aus.
     * Kommt nicht, wenn nur der Bildschirm ausgeht oder ein Anruf dazwischenkommt.
     */
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (erledigt || isFinishing()) return;
        if (darfSchlummern && !"timer".equals(art)) schlummern(); else aus();
    }

    /** Zweite Wahl: beim Timer „Noch einmal“ (gleiche Dauer neu starten), beim Wecker „Stopp“. */
    String[] wahl() {
        String stopp = getString(R.string.stop), schlummern = getString(R.string.snooze);
        if ("timer".equals(art)) return new String[]{stopp, getString(R.string.once_more)};
        return darfSchlummern ? new String[]{schlummern, stopp} : new String[]{stopp};
    }

    void nimm() {
        String w = wahl()[gewaehlt];
        if (w.equals(getString(R.string.snooze))) schlummern();
        else if (w.equals(getString(R.string.once_more))) {
            erledigt = true;
            still();
            long d = Plan.sp(this).getLong("timerDauer", 0);
            if (d > 0) { Plan.sp(this).edit().putLong("timer", System.currentTimeMillis() + d).apply(); Plan.planen(this); }
            finish();
        } else aus();
    }

    /** Taste, die den Alarm gerade beendet. Still ist er sofort, zu geht er erst beim Loslassen: sonst bekaeme der Sperrbildschirm
     *  dahinter das Loslassen ab, und bei der 0 oeffnet Punkt dort die Notrufwahl. */
    int zuTaste;
    final Runnable zu = () -> {
        int c = zuTaste;
        zuTaste = 0;
        if (c == 0 || erledigt || isFinishing()) return;
        if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) nimm(); else aus();
    };

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN) return super.onKeyUp(c, e);
        if (c == zuTaste) { h.removeCallbacks(zu); zu.run(); }
        return true;
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (zuTaste != 0) return true;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: gewaehlt = c == KeyEvent.KEYCODE_DPAD_UP ? 0 : Math.min(1, wahl().length - 1); anzeige.invalidate(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_0: // Zurueck und 0: immer aus
                zuTaste = c;
                still();
                h.postDelayed(zu, 5000); // falls das Loslassen nie ankommt
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: return super.onKeyDown(c, e);
            default: return true; // andere Tasten aendern nichts, damit nichts aus Versehen passiert
        }
    }

    /** Wie der PopDialog des Originals: Titel, Uhrzeit, darunter zwei Wahlen im Punkt-Menue-Stil. */
    final class Anzeige extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float k;

        Anzeige(Context c) { super(c); k = Punkt.scale(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        /** Andere Telefone: Ereignis-Bildschirm – Zustand klein mit Punkt, die Uhrzeit gross auf der Ankerlinie, Handlungen darunter. */
        void hoch(Canvas c) {
            float B = Punkt.grund(this, k);
            Punkt.zustandszeile(c, this, p, k, (einst != null && !einst.name.isEmpty() && !"timer".equals(art) ? einst.name : getString("timer".equals(art) ? R.string.timer_done : "aufwachen".equals(art) ? R.string.wake_up : R.string.alarm)), true);
            p.setColor(Punkt.FG); p.setTextSize(Punkt.FOCUS_T * k);
            c.drawText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()), Punkt.FOCUS_X, B, p);
            String[] w = wahl();
            float y = B + 56 * k;
            p.setTextSize(Punkt.ROW_T * k);
            for (int i = 0; i < w.length; i++) {
                boolean f = i == gewaehlt;
                p.setColor(f ? Punkt.FG : Punkt.DIM);
                c.drawText(w[i], f ? Punkt.FOCUS_X : Punkt.ROW_X, y, p);
                y += Punkt.ROW_H * k;
            }
            Punkt.fuss(c, this, p, k, new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date()), getString(R.string.hint_0_back_off));
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            if (!Punkt.MP02) { hoch(c); return; }
            c.save(); c.translate(0, Punkt.tiefer(this, k));   // andere Telefone: Auswahl auf die Ankerlinie (MP02: 0)
            p.setColor(Punkt.FG); p.setTextSize(Punkt.ROW_T * k);
            c.drawText((einst != null && !einst.name.isEmpty() && !"timer".equals(art) ? einst.name : getString("timer".equals(art) ? R.string.timer_done : "aufwachen".equals(art) ? R.string.wake_up : R.string.alarm)), Punkt.FOCUS_X, 30 * k, p);
            p.setColor(Punkt.DIM);
            c.drawText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()), Punkt.ROW_X, 62 * k, p);
            String[] w = wahl();
            float y = 84 * k;
            for (int i = 0; i < w.length; i++) {
                boolean f = i == gewaehlt;
                p.setColor(f ? Punkt.FG : Punkt.DIM);
                p.setTextSize((f ? Punkt.FOCUS_T : Punkt.ROW_T) * k);
                float zh = (f ? Punkt.FOCUS_H : Punkt.ROW_H) * k;
                c.drawText(w[i], f ? Punkt.FOCUS_X : Punkt.ROW_X, y + zh * 0.74f, p);
                y += zh;
            }
            c.restore();
        }
    }
}
