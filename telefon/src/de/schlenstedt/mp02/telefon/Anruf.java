package de.schlenstedt.mp02.telefon;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.TelecomManager;
import android.telecom.VideoProfile;
import android.view.Display;
import android.view.KeyEvent;
import android.view.WindowManager;
import de.schlenstedt.mp02.ui.Punkt;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gespraech wie bei Punkt: oben die Auswahl, unten Zustand („Eingehender Anruf“, „Anruf...“, „Im Gespräch“) und
 * Name mit Dauer. Punkt = Auswahl ausfuehren, Anruftaste = annehmen (halten = Lautsprecher), Zurueck = ablehnen/auflegen,
 * Ziffern = Tastentoene direkt (ohne Umweg ueber „Wähltasten“), * halten = stumm.
 * Bildschirm am Ohr: macht der Helfer ueber den Bewegungssensor (das MP02 hat keinen Annaeherungssensor).
 */
public class Anruf extends Activity {
    // Feste Schluessel der Auswahl; angezeigt wird die Uebersetzung (tafel.namen, in onCreate gefuellt)
    static final String ANNEHMEN = "Annehmen", ABLEHNEN = "Ablehnen", STILL = "Klingeln aus", AUFLEGEN = "Auflegen",
        LAUT_AN = "Lautsprecher anschalten", LAUT_AUS = "Lautsprecher ausschalten", STUMM = "Stumm",
        STUMM_AUS = "Stummschaltung aufheben", HALTEN = "Halten", WEITER = "Fortsetzen", WECHSELN = "Wechseln",
        LAUTER = "Lauter", LEISER = "Leiser", HINZU = "Anruf hinzufügen",
        LAUTSTAERKE = "Lautstärke", BLUETOOTH = "Bluetooth", NACHRICHT = "Nachricht senden", SPAETER = "Später erinnern", SPERREN = "Nummer blockieren", SPERREN_JA = "Wirklich blockieren?";
    private boolean sperrFrage;   // erst der zweite Druck sperrt: die Nummer ist danach dauerhaft stumm
    Tafel tafel;
    AudioManager audio;
    String toene = "", meldung = "", zuletzt = "";
    final Map<String, String> namen = new HashMap<>();
    boolean lang, vorn;
    /** Nach „Lautstaerke“: hoch/runter stellen die Lautstaerke (Balken des Systems), OK oder Zurueck beendet das. */
    boolean wahl;
    /** Anruftaste beim Klingeln gehalten: annehmen und, sobald das Gespraech steht, auf Lautsprecher. */
    boolean lautSoll;
    final Runnable neu = () -> { if (tafel != null) zeigen(); };
    final Runnable horcher = () -> runOnUiThread(neu);
    final Runnable schluss = this::finishAndRemoveTask;
    final Runnable takt = () -> { if (tafel != null) zeigen(); };
    final Runnable lautWeg = () -> { wahl = false; if (tafel != null) { tafel.laut = -1; tafel.invalidate(); } };
    final Runnable weg = () -> { meldung = ""; if (tafel != null) zeigen(); };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setBackgroundColor(Punkt.BG);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        tafel = new Tafel(this);
        tafel.grossOben = false;
        String[] k = {ANNEHMEN, ABLEHNEN, STILL, AUFLEGEN, LAUT_AN, LAUT_AUS, STUMM, STUMM_AUS, HALTEN, WEITER, WECHSELN, LAUTER, LEISER, HINZU,
            LAUTSTAERKE, NACHRICHT, SPAETER, SPERREN, BLUETOOTH, SPERREN_JA};
        int[] t = {R.string.answer, R.string.decline, R.string.silent, R.string.hang_up, R.string.speaker_on_action, R.string.speaker_off_action,
            R.string.mute, R.string.unmute, R.string.hold, R.string.resume, R.string.swap, R.string.louder, R.string.quieter, R.string.add_call,
            R.string.volume, R.string.send_message, R.string.remind_later, R.string.block_number, R.string.bluetooth, R.string.block_really};
        for (int i = 0; i < k.length; i++) tafel.namen.put(k[i], getString(t[i]));
        setContentView(tafel);
        Dienst.horcher = horcher;
    }

    @Override protected void onStart() { super.onStart(); vorn = true; Punkt.fenster(this); zeigen(); }

    /** Neuer Anruf, waehrend der Bildschirm noch vom vorigen offen ist: Auswahl und Tastentoene von vorn. */
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); sperrFrage = false; wahl = false; lautSoll = false; toene = ""; zeigen(); }
    @Override protected void onStop() { vorn = false; tafel.removeCallbacks(takt); super.onStop(); }

    @Override protected void onDestroy() {
        // nur den eigenen abmelden: bei einem neuen Anruf gleich nach dem Ende ist der neue Bildschirm schon angemeldet
        if (Dienst.horcher == horcher) Dienst.horcher = null;
        tafel.removeCallbacks(takt);
        tafel.removeCallbacks(schluss);
        tafel.removeCallbacks(weg);
        tafel = null;
        super.onDestroy();
    }

    /** Der wichtigste Anruf: zuerst der klingelnde, dann der laufende/waehlende, dann der gehaltene. */
    static Call haupt() {
        Call h = null;
        int rang = 9;
        for (Call c : Dienst.anrufe) {
            int s = c.getState();
            int r = s == Call.STATE_RINGING ? 0 : (s == Call.STATE_ACTIVE || s == Call.STATE_DIALING || s == Call.STATE_CONNECTING) ? 1 : s == Call.STATE_HOLDING ? 2 : 3;
            if (r < rang) { rang = r; h = c; }
        }
        return h;
    }

    static Call mit(int state) {
        for (Call c : Dienst.anrufe) if (c.getState() == state) return c;
        return null;
    }

    static String nummer(Call c) {
        Uri u = c.getDetails().getHandle();
        return u == null ? "" : u.getSchemeSpecificPart();
    }

    String wer(Call c) {
        String n = nummer(c);
        if (n.isEmpty()) return getString(R.string.unknown);
        if (!namen.containsKey(n)) {
            String x = MainActivity.name(this, n);
            if (x == null) x = c.getDetails().getCallerDisplayName();
            namen.put(n, x == null || x.isEmpty() ? n : x);
        }
        return namen.get(n);
    }

    String zustand(int s) {
        switch (s) {
            case Call.STATE_RINGING: return getString(R.string.incoming_call);
            case Call.STATE_DIALING: case Call.STATE_CONNECTING: case Call.STATE_NEW: case Call.STATE_SELECT_PHONE_ACCOUNT: return getString(R.string.calling);
            case Call.STATE_ACTIVE: return getString(R.string.in_call);
            case Call.STATE_HOLDING: return getString(R.string.on_hold);
            default: return getString(R.string.ended);
        }
    }

    /** Auswahl, Zustand und Dauer neu aufbauen; die Dauer tickt nur, solange der Bildschirm an ist. */
    void zeigen() {
        tafel.removeCallbacks(schluss);
        tafel.removeCallbacks(takt);
        Call h = haupt();
        List<String> p = new ArrayList<>();
        if (h == null) {
            tafel.zustand = getString(R.string.ended);
            wahl = false; lautSoll = false;
            tafel.rechts = null; tafel.zweit = null;
            tafel.meldung = "";
            tafel.punkte(p, 0);
            tafel.postDelayed(schluss, 1500); // „Beendet“ kurz zeigen
            return;
        }
        int s = h.getState();
        if (lautSoll && s == Call.STATE_ACTIVE) {
            lautSoll = false;
            if (Dienst.ich != null && !Dienst.lautsprecher()) Dienst.ich.setAudioRoute(CallAudioState.ROUTE_SPEAKER);
        }
        if (s == Call.STATE_RINGING) {
            // Wie Punkt (sim_incoming_options; auf Punkts Foto steht „Ablehnen“ oben); annehmen mit der Anruftaste
            p.add(STILL); if (!nummer(h).isEmpty()) p.add(NACHRICHT); p.add(SPAETER); if (!nummer(h).isEmpty()) p.add(sperrFrage ? SPERREN_JA : SPERREN);   // ablehnen mit Zurueck
        } else {
            // Wie Punkt (sim_incall_options): Halten bzw. Wechseln, Lautstaerke, Lautsprecher, Stumm; dazu Anruf hinzufuegen
            if (mit(Call.STATE_ACTIVE) != null && mit(Call.STATE_HOLDING) != null) p.add(WECHSELN);
            else if (s == Call.STATE_HOLDING) p.add(WEITER);
            else if (s == Call.STATE_ACTIVE) p.add(HALTEN);
            boolean waehlt = s == Call.STATE_DIALING || s == Call.STATE_CONNECTING;
            if (waehlt) p.add(Dienst.lautsprecher() ? LAUT_AUS : LAUT_AN);   // Punkts Foto: „Anruf…“ zeigt zuerst „Lautsprecher an“
            p.add(LAUTSTAERKE);
            if (!waehlt) p.add(Dienst.lautsprecher() ? LAUT_AUS : LAUT_AN);
            p.add(Dienst.stumm() ? STUMM_AUS : STUMM);
            if (Dienst.bluetooth()) p.add(BLUETOOTH);   // wie Punkt: nur mit verbundenem Geraet
            p.add(HINZU);
        }
        // Auswahl bleibt stehen; nur wenn sich der Zustand aendert (z. B. Klingeln -> Gespraech), wieder oben
        String schluessel = s + "/" + Dienst.anrufe.size();
        String alt = tafel.gewaehlt();
        int sel = p.indexOf(alt);
        if (alt != null && (alt.equals(LAUT_AN) || alt.equals(LAUT_AUS))) sel = Math.max(p.indexOf(LAUT_AN), p.indexOf(LAUT_AUS));
        if (alt != null && (alt.equals(STUMM) || alt.equals(STUMM_AUS))) sel = Math.max(p.indexOf(STUMM), p.indexOf(STUMM_AUS));
        if (alt != null && (alt.equals(SPERREN) || alt.equals(SPERREN_JA))) sel = Math.max(p.indexOf(SPERREN), p.indexOf(SPERREN_JA));
        if (!schluessel.equals(zuletzt) || sel < 0) sel = 0;
        zuletzt = schluessel;
        tafel.punkte(p, sel);
        tafel.zustand = zustand(s);
        tafel.zweit = null;
        tafel.pfeil = s == Call.STATE_RINGING ? 1 : s == Call.STATE_DIALING || s == Call.STATE_CONNECTING ? 2 : 0;
        for (Call x : Dienst.anrufe) if (x != h) { tafel.zweit = zustand(x.getState()) + ": " + wer(x); break; }
        tafel.links = wer(h);
        long seit = h.getDetails().getConnectTimeMillis();
        tafel.rechts = s == Call.STATE_ACTIVE && seit > 0 ? MainActivity.dauer(Math.max(0, (System.currentTimeMillis() - seit) / 1000)) : null;
        tafel.meldung = !meldung.isEmpty() ? meldung : s == Call.STATE_ACTIVE ? toene : "";
        tafel.invalidate();
        Display d = tafel.getDisplay();
        if (tafel.rechts != null && vorn && (d == null || d.getState() == Display.STATE_ON))
            tafel.postDelayed(takt, 1000 - (System.currentTimeMillis() - seit) % 1000 + 5);
    }

    void melde(String m) { meldung = m; tafel.removeCallbacks(weg); tafel.postDelayed(weg, 2500); zeigen(); }

    void lautstaerke(int richtung) {
        // Wie Punkt (SimInCallActivity): eigener Bildschirm mit der Zahl, verschwindet 2 s nach der letzten Taste
        audio.adjustStreamVolume(AudioManager.STREAM_VOICE_CALL, richtung, 0);
        wahl = true;
        tafel.laut = audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL);
        tafel.invalidate();
        tafel.removeCallbacks(lautWeg);
        tafel.postDelayed(lautWeg, 2000);
    }

    void lautsprecher() {
        if (Dienst.ich == null) return;
        boolean an = !Dienst.lautsprecher();
        Dienst.ich.setAudioRoute(an ? CallAudioState.ROUTE_SPEAKER : Dienst.bluetooth() ? CallAudioState.ROUTE_BLUETOOTH : CallAudioState.ROUTE_WIRED_OR_EARPIECE);
        melde(getString(an ? R.string.speaker_on : R.string.speaker_off));
    }

    void stumm() {
        if (Dienst.ich == null) return;
        boolean an = !Dienst.stumm();
        Dienst.ich.setMuted(an);
        melde(getString(an ? R.string.mute : R.string.mic_on));
    }

    void ausfuehren(Call h, String was) {
        if (was == null) return;
        switch (was) {
            case ANNEHMEN: h.answer(VideoProfile.STATE_AUDIO_ONLY); break;
            case ABLEHNEN: h.reject(false, null); break;
            case STILL:
                try { ((TelecomManager) getSystemService(TELECOM_SERVICE)).silenceRinger(); melde(getString(R.string.silence_ringer)); } catch (Exception ignored) { }
                break;
            case LAUT_AN: case LAUT_AUS: lautsprecher(); break;
            case STUMM: case STUMM_AUS: stumm(); break;
            case HALTEN: h.hold(); break;
            case WEITER: case WECHSELN: { Call g = mit(Call.STATE_HOLDING); if (g != null) g.unhold(); break; }
            case LAUTER: lautstaerke(AudioManager.ADJUST_RAISE); break;
            case LEISER: lautstaerke(AudioManager.ADJUST_LOWER); break;
            case BLUETOOTH:
                if (Dienst.ich != null) Dienst.ich.setAudioRoute(Dienst.ueberBluetooth() ? CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_BLUETOOTH);
                break;
            case LAUTSTAERKE: lautstaerke(AudioManager.ADJUST_SAME); break;
            case NACHRICHT: {
                String n = nummer(h); h.reject(false, null);
                try { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + n)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
                break;
            }
            case SPAETER: {   // wie Punkt: ablehnen und in 10 Minuten mit einem Wecker erinnern
                String w = wer(h); h.reject(false, null);
                java.util.Calendar z = java.util.Calendar.getInstance(); z.add(java.util.Calendar.MINUTE, 10);
                try {
                    startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                        .putExtra(android.provider.AlarmClock.EXTRA_HOUR, z.get(java.util.Calendar.HOUR_OF_DAY))
                        .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, z.get(java.util.Calendar.MINUTE))
                        .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, getString(R.string.call_reminder, w))
                        .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) { }
                break;
            }
            case SPERREN: sperrFrage = true; zeigen(); break;
            case SPERREN_JA: {
                String n = nummer(h); h.reject(false, null);
                try {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put(android.provider.BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, n);
                    getContentResolver().insert(android.provider.BlockedNumberContract.BlockedNumbers.CONTENT_URI, v);
                    android.widget.Toast.makeText(this, R.string.number_blocked, android.widget.Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) { }
                break;
            }
            case HINZU: startActivity(new Intent(this, Waehlen.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break;
            case AUFLEGEN: h.disconnect(); break;
            default: break;
        }
    }

    static char ton(int c) {
        if (c >= KeyEvent.KEYCODE_0 && c <= KeyEvent.KEYCODE_9) return (char) ('0' + c - KeyEvent.KEYCODE_0);
        if (c == KeyEvent.KEYCODE_POUND) return '#';
        if (c == KeyEvent.KEYCODE_STAR) return '*';
        return 0;
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN) return super.onKeyDown(c, e);
        Call h = haupt();
        if (h == null) { if (c == KeyEvent.KEYCODE_BACK) finishAndRemoveTask(); return true; }
        if (e.getRepeatCount() > 0) return true;
        boolean klingelt = h.getState() == Call.STATE_RINGING;
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: {
                boolean hoch = c == KeyEvent.KEYCODE_DPAD_UP;
                // Wie Punkt: die Handlungen sind eine gewoehnliche Liste; nur nach „Lautstaerke“ stellen hoch/runter die Lautstaerke
                if (wahl && !klingelt) lautstaerke(hoch ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER);
                else { tafel.bewege(hoch ? -1 : 1, false); if (sperrFrage) { sperrFrage = false; zeigen(); } }
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (wahl) lautWeg.run(); else ausfuehren(h, tafel.gewaehlt());
                return true;
            case KeyEvent.KEYCODE_CALL: case KeyEvent.KEYCODE_STAR: lang = false; e.startTracking(); return true;
            case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_ENDCALL:
                if (wahl && c == KeyEvent.KEYCODE_BACK) { lautWeg.run(); return true; }
                if (klingelt) h.reject(false, null); else h.disconnect();
                return true;
            default: break;
        }
        char t = ton(c);
        if (t != 0 && h.getState() == Call.STATE_ACTIVE) {
            h.playDtmfTone(t);
            toene = (toene + t).length() > 16 ? (toene + t).substring(1) : toene + t;
            zeigen();
        }
        return true;
    }

    @Override public boolean onKeyLongPress(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_CALL) {
            lang = true;
            Call h = haupt();
            if (h != null && h.getState() == Call.STATE_RINGING) { lautSoll = true; h.answer(VideoProfile.STATE_AUDIO_ONLY); melde(getString(R.string.speaker_on)); } // lang beim Klingeln = laut annehmen
            else if (h != null) lautsprecher();
            return true;
        }
        if (c == KeyEvent.KEYCODE_STAR) { lang = true; stumm(); return true; }
        return super.onKeyLongPress(c, e);
    }

    @Override public boolean onKeyUp(int c, KeyEvent e) {
        if (c == KeyEvent.KEYCODE_VOLUME_UP || c == KeyEvent.KEYCODE_VOLUME_DOWN) return super.onKeyUp(c, e);
        Call h = haupt();
        if ((c == KeyEvent.KEYCODE_CALL || c == KeyEvent.KEYCODE_STAR) && e.isTracking()) {
            if (!lang && !e.isCanceled() && h != null) {
                if (c == KeyEvent.KEYCODE_CALL && h.getState() == Call.STATE_RINGING) h.answer(VideoProfile.STATE_AUDIO_ONLY);
                if (c == KeyEvent.KEYCODE_STAR && h.getState() == Call.STATE_ACTIVE) { h.playDtmfTone('*'); h.stopDtmfTone(); toene += '*'; zeigen(); }
            }
            lang = false;
            return true;
        }
        if (ton(c) != 0) { if (h != null && h.getState() == Call.STATE_ACTIVE) h.stopDtmfTone(); return true; }
        return true;
    }
}
