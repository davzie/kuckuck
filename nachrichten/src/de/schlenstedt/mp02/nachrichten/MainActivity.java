package de.schlenstedt.mp02.nachrichten;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.text.InputType;
import android.text.Layout;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Apps;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Nachrichten (SMS) als Standard-App, aufgebaut wie das Punkt-Original (com.android.mms):
 * Liste: Vorlagen, Neue Nachricht, dann die Konversationen (Zaehler fuer Ungelesenes, D = Entwurf).
 * Konversation: Sprechblasen; hoch/runter von Nachricht zu Nachricht (lange seitenweise, 2 Zeilen bleiben),
 * Punkt = Menue zur Nachricht, # oder runter am Ende = Schreibfeld, Anruftaste = anrufen.
 * Schreibfeld: Punkt sendet, hoch/runter bewegt den Cursor zeilenweise; unten weiter = Menue
 * (Senden an …, Als Entwurf speichern, …), oben weiter = zurueck zu den Nachrichten, Zurueck = Entwurf.
 * Verbesserungen: eine Mitteilung je Nachricht (ein Ton), Datenbank nur im Hintergrund, kein Abfragen im Takt.
 */
public class MainActivity extends Activity {
    int vorlageNr = -1; // bearbeitete Vorlage (-1 = neue)
    static final int LISTE = 0, FADEN = 1, SCHREIBEN = 2, NUMMER = 3, VORLAGE_NEU = 4, MENUE = 5, KONTAKTE = 6, VORLAGEN = 7;
    static final String TRENN = "\u001e";

    interface Wahl { void nimm(String eintrag); }

    static final class Kopf {
        long id; final String nr; final long datum; int neu;
        Kopf(long id, String nr, long datum) { this.id = id; this.nr = nr; this.datum = datum; }
    }

    final ExecutorService bg = Executors.newSingleThreadExecutor();
    final Handler h = new Handler();
    SharedPreferences prefs;
    Zeilen zeilen;
    Faden fadenView;
    Punkt.Liste liste;
    Eingabe eingabe;
    TextView titel, sendenAn, toast;
    LinearLayout spalte, box;
    int modus = LISTE;
    long faden = -1, gewaehlt = -1, umzugVon = -1; // umzugVon: Faden, dessen Entwurf zum neuen Empfaenger umzieht
    String nr = "", name = "", mitText; // mitText: Text fuer die naechste neue Nachricht (Weiterleiten, Vorlage, Teilen)
    boolean einfuegen, gefragt;
    Wahl wahl;
    Runnable menueZurueck, menueHoch;
    List<Punkt.Item> kontakte;
    // Neue Nachricht wie bei Punkt (NewMultiPickContactsSendActivity): „Nummer hinzufuegen“ und „Suchen“ sind Eingabezeilen
    // in der Liste, darunter die Kontakte mit Kaestchen; „Speichern“ erscheint oben, sobald jemand angehakt ist.
    Eingabe feld;
    String such = "", nrFeld = "";
    final LinkedHashMap<String, String> haken = new LinkedHashMap<>();   // Nummer -> Name
    final List<String> mehrere = new ArrayList<>();   // weitere Empfaenger der naechsten Nachricht
    boolean feldBau;

    final Runnable neuLaden = () -> {
        if (modus == FADEN || modus == SCHREIBEN) ladeFaden(false);
        else if (modus == LISTE) ladeListe();
    };
    final Runnable toastWeg = () -> toast.setVisibility(View.GONE);
    final ContentObserver beobachter = new ContentObserver(h) {
        @Override public void onChange(boolean self) { h.removeCallbacks(neuLaden); h.postDelayed(neuLaden, 300); }
    };

    /** Kontakt umbenannt, neu oder geloescht (auch durch den Abgleich): Namen sofort neu. */
    final Runnable namenNeu = () -> {
        Sms.vergessen();
        kontakte = null;
        if (modus == KONTAKTE) ladeKontakte();
        else if (modus == FADEN || modus == SCHREIBEN) {   // nur bei anderem Namen neu laden, sonst spraenge der Verlauf ans Ende
            final String n = nr, alt = name;
            bg.execute(() -> { if (!Sms.name(this, n).equals(alt)) runOnUiThread(neuLaden); });
        } else neuLaden.run();
    };
    final ContentObserver kontaktBeobachter = new ContentObserver(h) {
        @Override public void onChange(boolean self) { h.removeCallbacks(namenNeu); h.postDelayed(namenNeu, 700); }
    };

    TextView text(float px, int farbe) {
        TextView t = new TextView(this);
        t.setTypeface(Punkt.FONT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px * Punkt.scale(this));
        t.setTextColor(farbe);
        t.setSingleLine(true);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = getSharedPreferences("nachrichten", MODE_PRIVATE);
        zeilen = new Zeilen(this);
        fadenView = new Faden(this);
        liste = new Punkt.Liste(this);
        eingabe = new Eingabe(this, getString(R.string.new_message));
        eingabe.setHintTextColor(Punkt.FAINT);
        sendenAn = text(24, Punkt.DIM);
        sendenAn.setPadding((int) (Punkt.ROW_X * Punkt.scale(this)), 0, 5, 0);
        sendenAn.setIncludeFontPadding(false);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final float k = Punkt.scale(this);
        // Punkts Schreibfeld: Blase wie eine eigene Nachricht, 1 px Umriss, Ecken 12, oben rechts spitz, bis sieben Zeilen
        GradientDrawable blase = new GradientDrawable();
        blase.setStroke(Math.max(1, Math.round(k)), Punkt.FG);
        float ecke = 12 * k;
        blase.setCornerRadii(new float[]{ecke, ecke, 0, 0, ecke, ecke, ecke, ecke});
        eingabe.setBackground(blase);
        eingabe.setPadding((int) (15 * k), 0, (int) (10 * k), (int) (4 * k));
        eingabe.setLineSpacing(-7.2f * k, 1);
        box.setPadding(0, 0, 0, (int) (14 * k));
        LinearLayout.LayoutParams feldLage = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        feldLage.setMargins((int) (30 * k), (int) (4 * k), (int) (5 * k), (int) (6 * k));
        box.addView(eingabe, feldLage);
        box.addView(sendenAn);
        spalte = new LinearLayout(this);
        spalte.setOrientation(LinearLayout.VERTICAL);
        spalte.addView(fadenView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        spalte.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        titel = text(24, Punkt.FG);
        titel.setPadding(Punkt.FOCUS_X, (int) (10 * Punkt.scale(this)), 5, (int) (10 * Punkt.scale(this)));
        toast = text(24, Punkt.FG);   // wie Punkts Meldung: allein und mittig, Zeilengroesse
        toast.setGravity(Gravity.CENTER); toast.setSingleLine(false);
        toast.setPadding(Punkt.ROW_X, 0, Punkt.ROW_X, 0);
        FrameLayout root = new FrameLayout(this);
        root.addView(zeilen);
        root.addView(spalte);
        root.addView(liste);
        feld = new Eingabe(this, "");
        feld.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.FOCUS_T * Punkt.scale(this));
        feld.setHintTextColor(Punkt.FAINT);
        feld.setBackground(null);
        feld.setPadding(Punkt.FOCUS_X, 0, 5, 0);
        feld.setIncludeFontPadding(false);
        feld.setVisibility(View.GONE);
        feld.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence a, int b, int c, int d) { }
            public void onTextChanged(CharSequence a, int b, int c, int d) { }
            public void afterTextChanged(android.text.Editable e) {
                if (feldBau || modus != KONTAKTE) return;
                Punkt.Item it = liste.current();
                if (it == null || !it.feld) return;
                if ("such".equals(it.tag)) { such = e.toString(); empfaenger("such"); } else nrFeld = e.toString();
            }
        });
        root.addView(feld, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (Punkt.FOCUS_H * Punkt.scale(this)), Gravity.TOP));
        root.addView(titel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(toast, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        toast.setVisibility(View.GONE);
        zeige(LISTE);
        String[] rechte = {Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.WRITE_EXTERNAL_STORAGE};
        for (String r : rechte) if (checkSelfPermission(r) != PackageManager.PERMISSION_GRANTED) { requestPermissions(rechte, 1); break; }
        absicht(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); absicht(i); }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { neuLaden.run(); }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        Sicherung.planen(this);
        Sms.vergessen(); kontakte = null; // Kontakte koennen inzwischen umbenannt oder neu angelegt sein
        titel.setBackgroundColor(Punkt.BG);
        toast.setBackgroundColor(Punkt.BG);
        Sms.offen = modus == FADEN || modus == SCHREIBEN ? faden : -1;
        getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI, true, beobachter);
        try { getContentResolver().registerContentObserver(ContactsContract.AUTHORITY_URI, true, kontaktBeobachter); } catch (Exception ignored) { }
        if (modus == KONTAKTE) ladeKontakte();
        if (!gefragt && !getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this))) {
            gefragt = true; // einmal je Start anbieten, diese App zur Standard-App zu machen
            try { startActivity(new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName())); }
            catch (Exception ignored) { }
        }
        neuLaden.run();
    }

    @Override protected void onPause() {
        super.onPause();
        Sms.offen = -1;
        getContentResolver().unregisterContentObserver(beobachter);
        getContentResolver().unregisterContentObserver(kontaktBeobachter);
        h.removeCallbacks(neuLaden);
        h.removeCallbacks(namenNeu);
        if (modus == SCHREIBEN) entwurf(eingabe.getText().toString()); // nichts verlieren, wenn ein Anruf kommt
    }

    @Override protected void onDestroy() { bg.shutdown(); super.onDestroy(); }

    void zeige(int m) {
        if (m == LISTE) mehrere.clear();
        if (modus != m) gewechselt = android.os.SystemClock.uptimeMillis();
        modus = m;
        fadenView.aktiv(m != SCHREIBEN);
        boolean schreibt = m == SCHREIBEN || m == NUMMER || m == VORLAGE_NEU;
        zeilen.setVisibility(m == LISTE ? View.VISIBLE : View.GONE);
        spalte.setVisibility(m == FADEN || schreibt ? View.VISIBLE : View.GONE);
        fadenView.setVisibility(m == FADEN || m == SCHREIBEN ? View.VISIBLE : View.GONE);
        box.setVisibility(schreibt ? View.VISIBLE : View.GONE);
        sendenAn.setVisibility(m == SCHREIBEN ? View.VISIBLE : View.GONE);
        liste.setVisibility(m == MENUE || m == KONTAKTE || m == VORLAGEN ? View.VISIBLE : View.GONE);
        if (m != KONTAKTE) { feld.setVisibility(View.GONE); feld.hideKeyboard(); }
        titel.setVisibility(m == MENUE && titel.getText().length() > 0 ? View.VISIBLE : View.GONE);
        Sms.offen = m == FADEN || m == SCHREIBEN ? faden : -1;
        if (schreibt) { eingabe.requestFocus(); eingabe.setSelection(eingabe.getText().length()); }
        else { eingabe.hideKeyboard(); (m == LISTE ? zeilen : m == FADEN ? fadenView : (View) liste).requestFocus(); }
    }

    void melde(String s) {
        toast.setText(s);
        toast.setVisibility(View.VISIBLE);
        h.removeCallbacks(toastWeg);
        h.postDelayed(toastWeg, 3000);
    }

    /** Menue im Punkt-Stil (wie TwoLineMenuAdapter/ChoiceDialog des Originals), Titel optional. */
    void menue(String t, List<String> eintraege, int sel, Wahl w, Runnable zurueck, Runnable hoch) {
        List<Punkt.Item> it = new ArrayList<>();
        for (String s : eintraege) it.add(new Punkt.Item(s));
        liste.set(it, sel);
        liste.hint = "";
        titel.setText(""); liste.ueberschrift = t == null || t.isEmpty() ? null : t;   // Titel wie bei Punkt direkt ueber der Auswahl
        if (eintraege.size() == 2 && eintraege.contains(getString(R.string.no))) { liste.frage = t; titel.setText(""); }   // Rueckfrage wie bei Punkt: grauer Grund
        wahl = w; menueZurueck = zurueck; menueHoch = hoch;
        zeige(MENUE);
    }

    /** Wie bei Punkt: „Nachricht löschen?“ und „Diese Vorlage löschen?“ mit Ja vorn, sonst Nein vorn. */
    void frage(String t, Runnable ja, Runnable nein) {
        final String jaText = getString(R.string.yes);
        boolean jaVorn = t.equals(getString(R.string.delete_message_q)) || t.equals(getString(R.string.delete_template_q));
        menue(t, jaVorn ? Arrays.asList(jaText, getString(R.string.no)) : Arrays.asList(getString(R.string.no), jaText), 0, e -> (jaText.equals(e) ? ja : nein).run(), nein, null);
    }

    /** Aufruf von aussen: sms:/smsto:-Adresse, Text teilen, oder Tippen auf die Mitteilung. */
    void absicht(Intent i) {
        if (i == null) return;
        final long f = i.getLongExtra("faden", -1);
        String text = i.getStringExtra("sms_body");
        if (text == null && Intent.ACTION_SEND.equals(i.getAction())) text = i.getStringExtra(Intent.EXTRA_TEXT);
        String an = Sms.nummer(i.getData());
        if (f >= 0) {
            bg.execute(() -> {
                String n = null;
                try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI, new String[]{Telephony.Sms.ADDRESS},
                        Telephony.Sms.THREAD_ID + "=?", new String[]{String.valueOf(f)}, Telephony.Sms.DATE + " DESC")) {
                    if (q != null && q.moveToFirst()) n = q.getString(0);
                } catch (Exception ignored) { }
                final String nn = n;
                if (nn != null) runOnUiThread(() -> oeffnen(f, nn));
            });
        } else if (an != null) { mitText = text; neuAn(an); }
        else if (text != null) { mitText = text; kontakte(); }
        setIntent(new Intent()); // nicht noch einmal ausfuehren
    }

    // ---------- Liste ----------

    String wann(long d) {
        Calendar c = Calendar.getInstance(), heute = Calendar.getInstance();
        c.setTimeInMillis(d);
        boolean gleich = c.get(Calendar.YEAR) == heute.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == heute.get(Calendar.DAY_OF_YEAR);
        return new SimpleDateFormat(gleich ? "HH:mm" : getString(R.string.date_time_pattern), Locale.getDefault()).format(new Date(d));
    }

    /** Beim ersten Oeffnen erst die juengsten Gespraeche (sofort etwas zu sehen), gleich danach alle. */
    void ladeListe() {
        if (zeilen.z.isEmpty()) ladeListe(ERSTE);
        ladeListe(0);
    }

    static final int ERSTE = 40;   // so viele Nachrichten liest der erste Schritt; reicht fuer mehr als einen Bildschirm
    int teilSel = -1;              // Auswahl, die der erste Schritt gesetzt hat; -1 = keiner

    void ladeListe(final int hoechstens) {
        bg.execute(() -> {
            LinkedHashMap<Long, Kopf> m = new LinkedHashMap<>();
            java.util.HashMap<String, Kopf> dienste = new java.util.HashMap<>();   // „SumUp“ und „SUMUP“ sind ein Gespraech
            try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.DATE},   // ohne Texte: die Liste zeigt keine
                    null, null, Telephony.Sms.DATE + " DESC" + (hoechstens > 0 ? " LIMIT " + hoechstens : ""))) {
                while (q != null && q.moveToNext()) {
                    long t = q.getLong(0);
                    Kopf k = m.get(t);
                    if (k == null) {
                        String a = q.getString(1), s = Sms.dienst(a) ? a.toLowerCase(Locale.ROOT) : null;
                        k = s == null ? null : dienste.get(s);
                        if (k == null) { k = new Kopf(t, a, q.getLong(4)); if (s != null) dienste.put(s, k); }
                        else k.id = Math.min(k.id, t);   // feste Kennung (Entwurf, Auswahl), egal wer zuletzt schrieb
                        m.put(t, k);
                    }
                    if (q.getInt(2) == Telephony.Sms.MESSAGE_TYPE_INBOX && q.getInt(3) == 0) k.neu++;
                }
            } catch (Exception ignored) { }
            if (hoechstens > 0 && m.isEmpty()) return;   // der zweite Schritt sagt, ob es wirklich keine gibt
            final java.util.Set<Kopf> koepfe = new java.util.LinkedHashSet<>(m.values());
            List<String> nummern = new ArrayList<>();
            for (Kopf k : koepfe) nummern.add(k.nr);
            Sms.namenLaden(this, nummern);
            final List<Zeilen.Z> l = new ArrayList<>();
            l.add(new Zeilen.Z(getString(R.string.templates), null, 0, false, "vorlagen"));
            l.add(new Zeilen.Z(getString(R.string.new_message), null, 0, false, "neu"));
            int sel = m.isEmpty() ? 1 : 2;
            for (Kopf k : koepfe) {
                if (k.id == gewaehlt) sel = l.size();
                l.add(new Zeilen.Z(Sms.name(this, k.nr), null, k.neu, prefs.contains("t" + k.id), k, Punkt.kurzDatum(this, k.datum)));
            }
            if (m.isEmpty()) l.add(new Zeilen.Z(getString(R.string.no_conversations), null, 0, false, null));
            final int s = sel;
            runOnUiThread(() -> {
                int n = s;
                if (hoechstens == 0 && teilSel >= 0 && zeilen.sel != teilSel) {   // inzwischen geblaettert: Auswahl behalten
                    Zeilen.Z z = zeilen.current();
                    n = zeilen.sel;
                    if (z != null && z.tag instanceof Kopf) for (int i = 0; i < l.size(); i++)
                        if (l.get(i).tag instanceof Kopf && ((Kopf) l.get(i).tag).id == ((Kopf) z.tag).id) n = i;
                }
                teilSel = hoechstens > 0 ? s : -1;
                zeilen.set(l, n, 2);
            });
        });
    }

    // ---------- Konversation ----------

    void oeffnen(long id, String nummer) {
        mehrere.clear();   // weitere Empfaenger gehoeren nur zur Nachricht, in der sie gewaehlt wurden
        faden = id; nr = nummer == null ? "" : nummer; Sms.offenNr = nr; name = Sms.NAMEN.containsKey(nr) ? Sms.NAMEN.get(nr) : nr;
        sendenAn.setText(getString(R.string.send_to, name));
        fadenView.set(name, new ArrayList<Faden.B>(), -1);
        zeige(FADEN);
        ladeFaden(true);
    }

    void schliessen() {
        if (faden >= 0) gewaehlt = faden;
        faden = -1;
        zeige(LISTE);
        ladeListe();
    }

    String entwurf() { return prefs.getString("t" + faden, ""); }

    void entwurf(String s) {
        if (faden < 0) return;
        if (s == null || s.trim().isEmpty()) prefs.edit().remove("t" + faden).apply();
        else prefs.edit().putString("t" + faden, s).apply();
    }

    /** Nachrichten im Hintergrund lesen; ungelesenZuerst: bei der ersten ungelesenen anfangen, sonst bei der letzten. */
    void ladeFaden(final boolean ungelesenZuerst) {
        final long f = faden;
        final String n0 = nr;
        if (f < 0) return;
        bg.execute(() -> {
            final String wer = Sms.name(this, n0);
            final List<Faden.B> l = new ArrayList<>();
            int neu = -1;
            long davor = 0; boolean davorIch = false;
            try (Cursor q = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.TYPE, Telephony.Sms.DATE, Telephony.Sms.READ},
                    Sms.wo(n0), Sms.woWerte(f, n0), Telephony.Sms.DATE + " ASC")) {
                while (q != null && q.moveToNext()) {
                    int typ = q.getInt(2);
                    if (typ == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue;
                    boolean ich = typ != Telephony.Sms.MESSAGE_TYPE_INBOX;
                    long zeit = q.getLong(3);   // Datum wie bei Punkt nur einmal je Folge innerhalb einer Minute
                    String kopf = !l.isEmpty() && ich == davorIch && zeit - davor < 60000 ? "" : wann(zeit);
                    davor = zeit; davorIch = ich;
                    if (typ == Telephony.Sms.MESSAGE_TYPE_FAILED) kopf = getString(R.string.not_sent);
                    else if (typ == Telephony.Sms.MESSAGE_TYPE_OUTBOX || typ == Telephony.Sms.MESSAGE_TYPE_QUEUED) kopf = getString(R.string.sending);
                    if (neu < 0 && !ich && q.getInt(4) == 0) neu = l.size();
                    l.add(new Faden.B(q.getLong(0), q.getString(1), kopf, ich, typ));
                }
            } catch (Exception ignored) { }
            try { // gelesen vermerken
                ContentValues v = new ContentValues();
                v.put(Telephony.Sms.READ, 1); v.put(Telephony.Sms.SEEN, 1);
                getContentResolver().update(Telephony.Sms.CONTENT_URI, v,
                    Sms.wo(n0) + " AND " + Telephony.Sms.READ + "=0", Sms.woWerte(f, n0));
            } catch (Exception ignored) { }
            Sms.leise(this);
            final int start = ungelesenZuerst ? neu : -1;
            runOnUiThread(() -> {
                if (faden != f) return;
                name = wer;
                if (mehrere.isEmpty()) sendenAn.setText(getString(R.string.send_to, wer));
                fadenView.set(wer, l, start);
                if (ungelesenZuerst && start < 0 && modus == FADEN) schreiben();   // wie Punkt: ohne Ungelesenes gleich ins Schreibfeld
            });
        });
    }

    void schreiben() {
        eingabe.setSingleLine(false);
        eingabe.setMaxLines(7);
        eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        eingabe.setHint(getString(R.string.new_message));
        String t = entwurf();
        if (mitText != null) { t = t.isEmpty() ? mitText : t + " " + mitText; mitText = null; }
        eingabe.setText(t);
        zeige(SCHREIBEN);
    }

    int zeile(boolean letzte) {
        Layout l = eingabe.getLayout();
        if (l == null) return 0;
        return letzte ? l.getLineCount() - 1 : l.getLineForOffset(eingabe.getSelectionStart());
    }

    void senden() {
        final String t = eingabe.getText().toString().trim();
        if (t.isEmpty()) { melde(getString(R.string.please_enter_message)); return; }
        entwurf("");
        eingabe.setText("");
        zeige(SCHREIBEN);   // wie Punkt: nach dem Senden steht man wieder im leeren Feld
        melde(getString(R.string.sending));
        final String an = nr;
        final List<String> weitere = new ArrayList<>(mehrere);
        mehrere.clear();
        bg.execute(() -> {
            Sms.senden(getApplicationContext(), an, t);
            for (String w : weitere) Sms.senden(getApplicationContext(), w, t);   // mehrere Empfaenger: je eine SMS
            runOnUiThread(() -> ladeFaden(false));
        });
    }

    /** Menue unter dem Schreibfeld (wie im Original: Senden an …, Als Entwurf speichern, …). */
    void schreibMenue() {
        final String text = eingabe.getText().toString();
        final String kopf = getString(R.string.send_to, "").trim(), zeile = sendenAn.getText().toString(),
            wem = zeile.startsWith(kopf) ? zeile.substring(kopf.length()).trim() : name,   // bei mehreren Empfaengern alle Namen
            alsEntwurf = getString(R.string.save_as_draft),
            zuKontakten = getString(R.string.add_to_contacts), empfaenger = getString(R.string.edit_recipient), vorlage = getString(R.string.template);
        List<String> e = new ArrayList<>(Arrays.asList(wem, alsEntwurf));
        if (name.equals(nr)) e.add(zuKontakten);
        e.addAll(Arrays.asList(empfaenger, vorlage, getString(R.string.delete_conversation)));
        menue(null, e, 0, w -> {
            if (w.equals(wem)) { zeige(SCHREIBEN); senden(); }
            else if (w.equals(alsEntwurf)) { entwurf(text); zeige(FADEN); if (!text.trim().isEmpty()) melde(getString(R.string.saved_as_draft)); }
            else if (w.equals(zuKontakten)) {
                entwurf(text);
                zeige(FADEN);
                if (!Apps.starte(this, new Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                        .putExtra(ContactsContract.Intents.Insert.PHONE, nr), Apps.KONTAKTE)) melde(getString(R.string.no_contacts_app));
            } else if (w.equals(empfaenger)) {
                // Text zieht zum neuen Empfaenger um; bis der gewaehlt ist, bleibt er als Entwurf hier (Abbrechen verliert nichts)
                entwurf(text); umzugVon = faden; mitText = text.trim().isEmpty() ? null : text; kontakte();
            }
            else if (w.equals(vorlage)) { entwurf(text); vorlagen(true); }
            else frage(getString(R.string.delete_conversation_q), () -> loeschen(faden, nr), () -> zeige(SCHREIBEN));
        }, () -> zeige(SCHREIBEN), () -> zeige(SCHREIBEN));
        // „Senden an“ steht bei der Auswahl klein ueber dem Namen, sonst passt der Name nicht in die Zeile
        List<Punkt.Item> it = new ArrayList<>();
        Punkt.Item an = new Punkt.Item(wem);
        an.ueber = kopf; an.zusammen = true;
        it.add(an);
        for (String s : e.subList(1, e.size())) it.add(new Punkt.Item(s));
        liste.set(it, 0);
    }

    /** Punkt auf einer Nachricht: Menue wie ConversationSingleMessage im Original. */
    void nachrichtMenue() {
        final Faden.B x = fadenView.gewaehlt();
        if (x == null) { schreiben(); return; }
        final String antworten = getString(R.string.reply), weiterleiten = getString(R.string.forward), anrufenText = getString(R.string.call),
            nochmal = getString(R.string.retry), alsNotiz = getString(R.string.save_as_note);
        List<String> e = new ArrayList<>(Arrays.asList(antworten, weiterleiten));
        if (x.typ == Telephony.Sms.MESSAGE_TYPE_FAILED) e.add(0, nochmal);
        e.addAll(Arrays.asList(alsNotiz, anrufenText, getString(R.string.delete)));
        final Uri u = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, x.id);
        menue(x.kopf, e, 0, w -> {
            if (w.equals(antworten)) schreiben();
            else if (w.equals(weiterleiten)) { mitText = x.text; kontakte(); }
            else if (w.equals(anrufenText)) { zeige(FADEN); anrufen(nr); }
            else if (w.equals(nochmal)) {
                zeige(FADEN);
                final String an = nr;
                bg.execute(() -> {
                    try { getContentResolver().delete(u, null, null); } catch (Exception ignored) { }
                    Sms.senden(getApplicationContext(), an, x.text);
                });
            } else if (w.equals(alsNotiz)) { zeige(FADEN); bg.execute(() -> notiz(x.text)); }
            else frage(getString(R.string.delete_message_q), () -> {
                zeige(FADEN);
                bg.execute(() -> { try { getContentResolver().delete(u, null, null); } catch (Exception ignored) { } });
            }, () -> zeige(FADEN));
        }, () -> zeige(FADEN), null);
    }

    /** Text als .txt in /sdcard/Notizen ablegen (dort liest ihn die App Notizen). */
    void notiz(String t) {
        File d = new File(Environment.getExternalStorageDirectory(), "Notizen");
        boolean ok = d.isDirectory() || d.mkdirs();
        if (ok) {
            File f = new File(d, new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(new Date()) + ".txt");
            try (OutputStream o = new FileOutputStream(f)) { o.write(t.getBytes(StandardCharsets.UTF_8)); }
            catch (Exception e) { ok = false; }
        }
        final boolean gut = ok;
        runOnUiThread(() -> melde(getString(gut ? R.string.saved_as_note : R.string.save_failed)));
    }

    void anrufen(String n) {
        if (n == null || n.isEmpty()) return;
        // wie Punkt: Anrufen ruft direkt an (ohne Erlaubnis: Waehlfeld mit der Nummer)
        try { if (checkSelfPermission(android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED) { startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", n, null))); return; } } catch (Exception ignored) { }
        if (!Apps.starte(this, new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)), Apps.TELEFON)) melde(getString(R.string.no_phone_app));
    }

    void loeschen(final long id, final String an) {
        prefs.edit().remove("t" + id).apply();
        faden = -1;
        zeige(LISTE);
        bg.execute(() -> {
            try { getContentResolver().delete(Uri.withAppendedPath(Telephony.Threads.CONTENT_URI, String.valueOf(id)), null, null); }
            catch (Exception e) {
                try { getContentResolver().delete(Telephony.Sms.CONTENT_URI, Telephony.Sms.THREAD_ID + "=?", new String[]{String.valueOf(id)}); }
                catch (Exception ignored) { }
            }
            if (Sms.dienst(an)) try { getContentResolver().delete(Telephony.Sms.CONTENT_URI, Sms.wo(an), Sms.woWerte(id, an)); }
            catch (Exception ignored) { }
            runOnUiThread(this::ladeListe);
        });
    }

    // ---------- Empfaenger, Vorlagen ----------

    /** Nummern, die nur auf der SIM stehen und in der Auswahl verborgen sind. */
    final java.util.Set<String> simNummern = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Neue Nachricht: Empfaenger waehlen – wie bei Punkt: Nummer eintippen, Kontakte suchen und anhaken, Speichern. */
    void kontakte() {
        such = ""; nrFeld = ""; haken.clear();
        zeige(KONTAKTE);
        empfaenger("such");
        if (kontakte == null) ladeKontakte();
    }

    void ladeKontakte() {
        bg.execute(() -> {
            final List<Punkt.Item> k = new ArrayList<>();
            java.util.Set<Long> weg = de.schlenstedt.mp02.ui.Kontakte.verborgen(this);
            try (Cursor q = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.CONTACT_ID},
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
                while (q != null && q.moveToNext()) if (q.getString(1) != null) {
                    if (weg.contains(q.getLong(2))) simNummern.add(q.getString(1));
                    k.add(new Punkt.Item(q.getString(0) == null ? q.getString(1) : q.getString(0), null, q.getString(1)));
                }
            } catch (Exception ignored) { }
            runOnUiThread(() -> {
                kontakte = k;
                if (modus == KONTAKTE) { Punkt.Item c = liste.current(); empfaenger(c == null ? "such" : c.tag); }
            });
        });
    }

    /** Liste der Empfaengerauswahl neu aufbauen; waehle = tag der Zeile, die gewaehlt bleibt. */
    void empfaenger(Object waehle) {
        List<Punkt.Item> it = new ArrayList<>();
        if (!haken.isEmpty()) { Punkt.Item sp = new Punkt.Item(getString(R.string.save), null, "speichern"); sp.rechts = String.valueOf(haken.size()); it.add(sp); }
        Punkt.Item n = new Punkt.Item(nrFeld.isEmpty() ? getString(R.string.add_number) : nrFeld, null, "nr"); n.feld = true; it.add(n);
        Punkt.Item f = new Punkt.Item(such.isEmpty() ? getString(R.string.search) : such, null, "such"); f.feld = true; it.add(f);
        String s = such.trim().toLowerCase(Locale.getDefault());
        if (kontakte != null) for (Punkt.Item k : kontakte) {
            String nr0 = (String) k.tag;
            if (s.isEmpty() && simNummern.contains(nr0) && !haken.containsKey(nr0)) continue; // nur ueber die Suche
            if (!s.isEmpty() && !k.text.toLowerCase(Locale.getDefault()).contains(s) && !nr0.replace(" ", "").contains(s)) continue;
            Punkt.Item x = new Punkt.Item(k.text, null, nr0);
            x.haken = haken.containsKey(nr0) ? 2 : 1;
            it.add(x);
        }
        int sel = 0;
        for (int i = 0; i < it.size(); i++) if (waehle != null && waehle.equals(it.get(i).tag)) sel = i;
        liste.set(it, sel);
        liste.hint = "";
        liste.versatz = VERSATZ;
        feldZeigen();
    }

    static final int VERSATZ = 9;   // Punkts Empfaengerauswahl steht 9 Punkte tiefer als seine anderen Listen (am MP02 gemessen)

    /** Ist eine Eingabezeile gewaehlt, steht dort das Textfeld (40 gross, wie Punkts EditText2 mit Fokus). */
    void feldZeigen() {
        Punkt.Item it = liste.current();
        if (modus != KONTAKTE || it == null || !it.feld) { feld.setVisibility(View.GONE); feld.hideKeyboard(); liste.requestFocus(); return; }
        boolean nr0 = "nr".equals(it.tag);
        feldBau = true;
        feld.setInputType(nr0 ? InputType.TYPE_CLASS_PHONE : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Wie bei Punkt: auf Deutsch (und Niederlaendisch) ist der Hinweis im Feld 34 statt 40 gross, damit er passt
        android.text.SpannableString hin = new android.text.SpannableString(getString(nr0 ? R.string.add_number : R.string.search));
        String sp = Locale.getDefault().getLanguage();
        if (sp.equals("de") || sp.equals("nl")) hin.setSpan(new android.text.style.AbsoluteSizeSpan((int) (34 * Punkt.scale(this))), 0, hin.length(), 0);
        feld.setHint(hin);
        String t = nr0 ? nrFeld : such;
        if (!t.equals(feld.getText().toString())) { feld.setText(t); }
        feld.setSelection(feld.getText().length());
        feldBau = false;
        float k = Punkt.scale(this);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) feld.getLayoutParams();
        int top = (int) ((Punkt.kopf(liste.getHeight() / k) + VERSATZ) * k);
        if (lp.topMargin != top) { lp.topMargin = top; feld.setLayoutParams(lp); }
        feld.setVisibility(View.VISIBLE);
        feld.requestFocus();
    }

    /** Speichern: an die angehakten Empfaenger schreiben (der erste bekommt den Verlauf, die anderen je eine SMS). */
    void speichern() {
        if (haken.isEmpty()) return;
        List<String> n = new ArrayList<>(haken.keySet());
        mehrere.clear(); mehrere.addAll(n.subList(1, n.size()));
        neuAn(n.get(0));
    }

    void neuAn(final String an) {
        bg.execute(() -> {
            long id = -1;
            try { id = Telephony.Threads.getOrCreateThreadId(this, an); } catch (Exception ignored) { }
            final long t = id;
            runOnUiThread(() -> {
                if (t < 0) { zeige(LISTE); melde(getString(R.string.number_not_possible)); return; }
                if (umzugVon >= 0) { prefs.edit().remove("t" + umzugVon).apply(); umzugVon = -1; } // Entwurf ist mit umgezogen
                oeffnen(t, an);
                if (!mehrere.isEmpty()) {
                    StringBuilder b = new StringBuilder(Sms.name(this, an));
                    for (String w : mehrere) b.append(", ").append(haken.containsKey(w) ? haken.get(w) : w);
                    sendenAn.setText(getString(R.string.send_to, b.toString()));
                }
                schreiben();
            });
        });
    }

    List<String> vorlagenText() {
        String s = prefs.getString("vorlagen", null);
        if (s == null) return new ArrayList<>(Arrays.asList(getResources().getStringArray(R.array.default_templates)));
        return s.isEmpty() ? new ArrayList<String>() : new ArrayList<String>(Arrays.asList(s.split(TRENN)));
    }

    void vorlagenSichern(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() > 0 ? TRENN : "").append(s);
        prefs.edit().putString("vorlagen", b.toString()).apply();
    }

    void vorlagen(boolean insText) {
        einfuegen = insText;
        List<Punkt.Item> it = new ArrayList<>();
        it.add(new Punkt.Item(getString(R.string.new_template), null, null));
        List<String> v = vorlagenText();
        for (int i = 0; i < v.size(); i++) it.add(new Punkt.Item(v.get(i), null, i));
        liste.set(it, v.isEmpty() ? 0 : 1);
        liste.hint = getString(R.string.hint_0_delete_template);
        zeige(VORLAGEN);
    }

    // ---------- Tasten ----------

    long gewechselt;   // wann die jetzige Seite kam

    /**
     * Die Tastatur meldet einen Druck auf die Mitteltaste im Textfeld doppelt (Enter und die Taste selbst), und gehaltene
     * Tasten wiederholen sich. Was vor dem Seitenwechsel gedrueckt wurde, darf auf der neuen Seite nichts ausloesen,
     * sonst oeffnet ein Druck das Menue und sendet sofort.
     */
    boolean alterDruck(KeyEvent e) {
        int c = e.getKeyCode();
        if (e.getAction() != KeyEvent.ACTION_DOWN || (c != KeyEvent.KEYCODE_DPAD_CENTER && c != KeyEvent.KEYCODE_ENTER)) return false;
        if (e.getDownTime() > 0) return e.getDownTime() <= gewechselt;
        return android.os.SystemClock.uptimeMillis() - gewechselt < 400;   // von der Tastatur erzeugtes Enter hat keine Zeit
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (alterDruck(e)) return true;
        if (modus == KONTAKTE && feld.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            Punkt.Item it = liste.current();
            if (c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (liste.move(c == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1)) feldZeigen();
                return true;
            }
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (it != null && "nr".equals(it.tag) && !nrFeld.trim().isEmpty()) { haken.put(nrFeld.trim(), nrFeld.trim()); nrFeld = ""; speichern(); }
                return true;
            }
            if (c == KeyEvent.KEYCODE_BACK) { mitText = null; umzugVon = -1; zeige(LISTE); ladeListe(); return true; }
        }
        if (box.getVisibility() == View.VISIBLE && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            String t = eingabe.getText().toString().trim();
            if (c == KeyEvent.KEYCODE_CALL && modus == SCHREIBEN) { if (t.isEmpty()) anrufen(nr); else senden(); return true; }   // wie Punkt: sendet, im leeren Feld ruft sie an
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) {
                if (modus == SCHREIBEN) schreibMenue();   // wie Punkt: erst das Menue, „Senden“ ist vorgewaehlt
                else if (modus == NUMMER) { if (t.isEmpty()) melde(getString(R.string.to)); else neuAn(t); }
                else if (vorlageNr >= 0) {   // vorhandene Vorlage: Menue „Speichern · Löschen“ wie Punkt
                    final int nr = vorlageNr; final boolean ins = einfuegen;
                    final String sp = getString(R.string.save), lo = getString(R.string.delete);
                    menue(null, Arrays.asList(sp, lo), 0, x -> {
                        List<String> v = vorlagenText();
                        if (nr < v.size()) { if (x.equals(lo) || t.isEmpty()) v.remove(nr); else v.set(nr, t); }
                        vorlagenSichern(v); vorlageNr = -1; vorlagen(ins);
                    }, () -> zeige(VORLAGE_NEU), null);
                }
                else { if (!t.isEmpty()) { List<String> v = vorlagenText(); v.add(t); vorlagenSichern(v); } vorlagen(einfuegen); }
                return true;
            }
            if (c == KeyEvent.KEYCODE_BACK) {
                if (modus == SCHREIBEN) {
                    entwurf(eingabe.getText().toString());
                    schliessen();
                    if (!t.isEmpty()) melde(getString(R.string.saved_as_draft));
                } else if (modus == NUMMER) kontakte();
                else vorlagen(einfuegen);
                return true;
            }
            if (modus == SCHREIBEN && c == KeyEvent.KEYCODE_DPAD_UP && zeile(false) == 0) { // oben raus: zurueck zu den Nachrichten
                entwurf(eingabe.getText().toString());
                zeige(FADEN);
                return true;
            }
            if (modus == SCHREIBEN && c == KeyEvent.KEYCODE_DPAD_DOWN && zeile(false) >= zeile(true)) { schreibMenue(); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        switch (modus) {
            case FADEN:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: fadenView.bewegen(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: if (!fadenView.bewegen(1)) schreiben(); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: nachrichtMenue(); return true;
                    case KeyEvent.KEYCODE_POUND: schreiben(); return true;
                    case KeyEvent.KEYCODE_CALL: anrufen(nr); return true;
                    case KeyEvent.KEYCODE_BACK: schreiben(); return true;   // wie Punkt: erst zurueck ins Feld, von dort zur Liste
                    default: return super.onKeyDown(c, e);
                }
            case MENUE: case KONTAKTE: case VORLAGEN: {
                Punkt.Item it = liste.current();
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (modus == MENUE && liste.selected() == 0 && menueHoch != null) { menueHoch.run(); return true; }
                        liste.move(-1); if (modus == KONTAKTE) feldZeigen(); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); if (modus == KONTAKTE) feldZeigen(); return true;
                    case KeyEvent.KEYCODE_BACK:
                        if (modus == MENUE) menueZurueck.run();
                        else if (modus == VORLAGEN && einfuegen) schreiben();
                        else { mitText = null; umzugVon = -1; zeige(LISTE); ladeListe(); }
                        return true;
                    case KeyEvent.KEYCODE_0: case KeyEvent.KEYCODE_DEL:
                        if (modus == VORLAGEN && it != null && it.tag != null) {
                            final int i = (Integer) it.tag;
                            final boolean ins = einfuegen;
                            frage(getString(R.string.delete_template_q), () -> { List<String> v = vorlagenText(); if (i < v.size()) v.remove(i); vorlagenSichern(v); vorlagen(ins); }, () -> vorlagen(ins));
                        }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                        if (it == null) return true;
                        if (modus == MENUE) wahl.nimm(it.text);
                        else if (modus == KONTAKTE) {
                            if ("speichern".equals(it.tag)) speichern();
                            else if (it.tag instanceof String && !it.feld) {
                                String n = (String) it.tag;
                                if (haken.containsKey(n)) haken.remove(n); else haken.put(n, it.text);
                                empfaenger(n);
                            }
                        } else if (it.tag == null) {
                            eingabe.setSingleLine(false);
                            eingabe.setMaxLines(7);
                            eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                            eingabe.setHint(getString(R.string.new_template));
                            eingabe.setText("");
                            vorlageNr = -1;
                            zeige(VORLAGE_NEU);
                        } else if (einfuegen) { mitText = it.text; schreiben(); }
                        else {   // wie Punkt: aus der Vorlagenliste wird bearbeitet, verschickt wird nur aus dem Schreibmenue
                            eingabe.setSingleLine(false);
                            eingabe.setMaxLines(7);
                            eingabe.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                            eingabe.setHint(getString(R.string.new_template));
                            eingabe.setText(it.text);
                            eingabe.setSelection(it.text.length());
                            vorlageNr = (Integer) it.tag;
                            zeige(VORLAGE_NEU);
                        }
                        return true;
                    default: return super.onKeyDown(c, e);
                }
            }
            case LISTE: {
                Zeilen.Z z = zeilen.current();
                Kopf k = z != null && z.tag instanceof Kopf ? (Kopf) z.tag : null;
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: zeilen.move(-1); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: zeilen.move(1); return true;
                    case KeyEvent.KEYCODE_POUND: case KeyEvent.KEYCODE_F1: kontakte(); return true;   // F1 wie Punkt: neue Nachricht
                    case KeyEvent.KEYCODE_F3:   // wie Punkt: Kontakt zur Konversation zeigen bzw. anlegen
                        if (k != null) try { startActivity(new Intent(android.provider.ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.parse("tel:" + k.nr))); } catch (Exception ignored) { }
                        return true;
                    case KeyEvent.KEYCODE_CALL: if (k != null) anrufen(k.nr); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                        if (z == null) return true;
                        if ("vorlagen".equals(z.tag)) vorlagen(false);
                        else if ("neu".equals(z.tag)) kontakte();
                        else if (k != null) oeffnen(k.id, k.nr);
                        return true;
                    case KeyEvent.KEYCODE_0: case KeyEvent.KEYCODE_DEL:
                        if (k == null) return true;
                        final long id = k.id;
                        gewaehlt = id;
                        frage(getString(R.string.delete_conversation_q), () -> loeschen(id, k.nr), () -> { zeige(LISTE); ladeListe(); });
                        return true;
                    default: return super.onKeyDown(c, e);
                }
            }
            default: return super.onKeyDown(c, e);
        }
    }
}
