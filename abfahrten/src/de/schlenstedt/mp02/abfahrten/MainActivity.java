package de.schlenstedt.mp02.abfahrten;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import de.schlenstedt.mp02.ui.Punkt;

/**
 * Abfahrten und Verbindungen im Stil der Punkt-Apps. Daten: Transitous (bundesweite Fahrplaene mit Echtzeit).
 * Start: erste Zeile = Verbindung suchen, darunter gemerkte Haltestellen. # suchen, 0 zweimal = entfernen.
 * Tafel: hoch/runter blaettern, * neu laden. Verbindungen: Punkt = Einzelheiten, 4/6 = frueher/spaeter.
 */
public class MainActivity extends Activity {
    static final int FAINT = 0x55ffffff; // Hintergrund, Schrift und Grau werden beim Zeichnen aus Punkt gelesen (im Helfer umschaltbar)
    static final String API = "https://api.transitous.org/api/";
    static final int FAVS = 0, BOARD = 1, SEARCH = 2, TRIPS = 3, TRIP = 4;
    static final int PICK_FAV = 0, PICK_FROM = 1, PICK_TO = 2;

    Typeface font, bold;
    float k = 1f; // Schriftgroesse aus den Systemeinstellungen
    SharedPreferences prefs;
    final List<String[]> favs = new ArrayList<>();   // {id, name}
    final List<String[]> found = new ArrayList<>();  // {id, name}
    final List<Dep> deps = new ArrayList<>();
    final List<Trip> trips = new ArrayList<>();
    String[] stop, from, to;
    String prevCursor, nextCursor;
    String ziel; long arriveAt; // aus dem Kalender: Ort und Beginn des Termins
    int screen = FAVS, purpose = PICK_FAV, selFav, selFound, selTrip, scroll;
    boolean confirmDelete;
    String status = "";
    long loadedAt;
    volatile boolean busy;
    Board board;
    Punkt.Liste liste; // Listen im Stil des Punkt-Menues
    EditText input;
    LinearLayout searchBox;
    final Handler h = new Handler();
    final Runnable tick = new Runnable() {
        @Override public void run() {
            // Tafel: Echtzeit alle 60 s neu (jeder Abruf weckt das Funkmodul), Minutenanzeige alle 15 s; Listen ruhen
            if (screen == BOARD && !busy && System.currentTimeMillis() - loadedAt > 60000) load();
            if (screen == BOARD || screen == TRIP) board.invalidate();
            h.postDelayed(this, 15000);
        }
    };

    static final class Dep { String line, dir, track; long when, plan; boolean rt, cancelled; }
    static final class Leg { String mode, line, dir, from, to, track; long start, plan, end; int mins; boolean cancelled; }
    static final class Trip { long start, end, plan; int transfers; List<Leg> legs = new ArrayList<>(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        font = Punkt.FONT;
        bold = Typeface.create(font, Typeface.BOLD);
        k = Punkt.scale(this);
        prefs = getSharedPreferences("abfahrten", MODE_PRIVATE);
        readFavs();
        board = new Board(this);
        liste = new Punkt.Liste(this);
        input = new EditText(this);
        input.setSingleLine(true);
        input.setTypeface(font);
        input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k);
        input.setTextColor(Punkt.FG);
        input.setHintTextColor(Punkt.DIM);
        input.setBackgroundTintList(ColorStateList.valueOf(Punkt.DIM));
        input.setDefaultFocusHighlightEnabled(false);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v, a, e) -> { search(); return true; });
        searchBox = new LinearLayout(this);
        searchBox.setOrientation(LinearLayout.VERTICAL);
        searchBox.setPadding(Punkt.ROW_X - 4, 8, 16, 0);
        searchBox.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(searchBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(board, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(liste, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        ziel = getIntent().getStringExtra("ziel");
        arriveAt = getIntent().getLongExtra("an", 0);
        if (ziel != null) openSearch(PICK_FROM);
        else         if (favs.isEmpty()) openSearch(PICK_FAV); else show(FAVS);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); board.invalidate(); liste.invalidate(); h.post(tick); }
    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
        if (ortungAus != null) { ortungAus.run(); ortungAus = null; status = ""; fill(); } // GPS nicht im Hintergrund weiterlaufen lassen
    }
    @Override protected void onDestroy() { if (ortungAus != null) { ortungAus.run(); ortungAus = null; } super.onDestroy(); }
    Runnable ortungAus; // laufende Ortung abbrechen (GPS nicht weiterlaufen lassen)

    // ---------- Favoriten ----------

    void readFavs() {
        favs.clear();
        try {
            JSONArray a = new JSONArray(prefs.getString("favs", "[]"));
            for (int i = 0; i < a.length(); i++) favs.add(new String[]{a.getJSONArray(i).getString(0), a.getJSONArray(i).getString(1)});
        } catch (Exception ignored) { }
    }

    void writeFavs() {
        JSONArray a = new JSONArray();
        for (String[] f : favs) a.put(new JSONArray().put(f[0]).put(f[1]));
        prefs.edit().putString("favs", a.toString()).apply();
    }

    void remember(String[] f) {
        if (f == HIER || isPlace(f[0])) return;
        for (String[] x : favs) if (x[0].equals(f[0])) return;
        favs.add(f);
        writeFavs();
    }

    /** Zeilen der Startseite: 0 = Verbindung suchen, danach die Haltestellen. */
    int favRows() { return favs.size() + 1; }

    // ---------- Ansichten ----------

    void show(int s) {
        screen = s;
        status = "";
        confirmDelete = false;
        boolean search = s == SEARCH;
        searchBox.setVisibility(search ? View.VISIBLE : View.GONE);
        if (search) input.requestFocus();
        else { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0); board.requestFocus(); }
        boolean list = s == FAVS || s == SEARCH || s == TRIPS;
        liste.setVisibility(list ? View.VISIBLE : View.GONE);
        board.setVisibility(list ? View.GONE : View.VISIBLE);
        if (list && !search) liste.requestFocus();
        fill();
        board.invalidate();
    }

    /** Liste fuer die aktuelle Ansicht neu fuellen; Status als Hinweiszeile unten. */
    void fill() {
        List<Punkt.Item> it = new ArrayList<>();
        int sel = 0;
        if (screen == FAVS) {
            it.add(new Punkt.Item("Verbindung", "suchen", null));
            for (String[] f : favs) it.add(new Punkt.Item(f[1], "Abfahrten", null));
            sel = selFav;
        } else if (screen == SEARCH) {
            for (String[] f : found) it.add(new Punkt.Item(f[1]));
            sel = Math.max(0, selFound);
        } else if (screen == TRIPS) {
            for (Trip t : trips) it.add(new Punkt.Item(hm(t.start) + " – " + hm(t.end), tripSub(t), null));
            sel = selTrip;
        }
        liste.set(it, sel);
        // Tastenhinweis (nur mit Tastenhilfe) und Meldung (immer) getrennt; Meldung nur bei Aenderung neu setzen
        String hint = "";
        if (screen == FAVS) hint = "# Haltestelle suchen";
        if (screen == TRIPS) hint = "4 früher · 6 später · 5 Rückfahrt";
        if (screen == SEARCH && found.isEmpty()) hint = "Name eingeben, dann Punkt";
        liste.hint = hint;
        if (!status.equals(liste.status())) liste.status(status);
        liste.invalidate();
    }

    String tripSub(Trip t) {
        StringBuilder sb = new StringBuilder();
        for (Leg g : t.legs) {
            if (g.mode.equals("WALK")) continue;
            if (sb.length() > 0) sb.append(" › ");
            sb.append(modeName(g.mode, g.line));
        }
        if (sb.length() == 0) sb.append("Fußweg");
        long dur = (t.end - t.start) / 60000;
        sb.append(" · ").append(dur >= 60 ? dur / 60 + " h " + dur % 60 : String.valueOf(dur)).append(" min");
        sb.append(t.transfers == 0 ? " · direkt" : " · " + t.transfers + "× um");
        long late = 0;
        for (Leg g : t.legs) if (!g.mode.equals("WALK")) { late = g.plan > 0 ? Math.round((g.start - g.plan) / 60000.0) : 0; break; }
        if (late >= 1) sb.append(" · +").append(late);
        return sb.toString();
    }

    void openSearch(int why) {
        purpose = why;
        input.setText("");
        input.setHint(why == PICK_FROM ? "Von" : why == PICK_TO ? "Nach" : "Haltestelle");
        found.clear();
        // Ohne Suchwort stehen die gemerkten Haltestellen zur Auswahl
        if (why != PICK_TO) found.add(HIER);
        if (why == PICK_TO) { // Zuhause aus der Karte (dort 0 auf einem Suchtreffer) als Ziel anbieten
            de.schlenstedt.mp02.ui.Zuhause z = de.schlenstedt.mp02.ui.Zuhause.lesen();
            if (z != null) found.add(new String[]{String.format(Locale.ROOT, "%.6f,%.6f", z.lat, z.lon), "Nach Hause"});
        }
        if (why != PICK_FAV) found.addAll(favs);
        selFound = -1;
        show(SEARCH);
    }

    static final String[] HIER = {"@hier", "Mein Standort"};

    void picked(String[] f) {
        if (f == HIER) { locate(); return; }
        remember(f);
        if (purpose == PICK_FAV) { stop = f; deps.clear(); scroll = 0; show(BOARD); load(); }
        else if (purpose == PICK_FROM) { from = f; if (ziel != null) resolveZiel(); else openSearch(PICK_TO); }
        else { to = f; trips.clear(); selTrip = 0; prevCursor = nextCursor = null; show(TRIPS); plan(null); }
    }

    // ---------- Standort ----------

    /** Einmalige Ortung, sparsam: frische letzte Position, sonst Netz, sonst GPS mit Zeitlimit. Danach sofort aus. */
    void locate() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            // Speicher dazu: die Position wird mit Karte und Wetter geteilt (/sdcard/MP02/ort.txt)
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            return;
        }
        // frische Position (auch von Karte oder Wetter gerade erst bestimmt) kostet keinen Strom
        android.location.Location best = de.schlenstedt.mp02.ui.Ortung.frisch(this, 5 * 60000L, 500f);
        if (best != null) { located(best); return; }
        // Einmalige Ortung: WLAN und Funkzellen, dazu GPS, falls vorhanden und eingeschaltet
        if (ortungAus != null) return; // laeuft schon
        status = "Suche Standort …"; fill();
        ortungAus = de.schlenstedt.mp02.ui.Ortung.finden(this, (l, err) -> {
            ortungAus = null;
            if (isDestroyed()) return;
            if (l != null) located(l); else { status = err; fill(); }
        });
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (r.length > 0 && r[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) locate();
    }

    void located(android.location.Location l) {
        if (purpose == PICK_FAV) { nearby(l.getLatitude() + "," + l.getLongitude()); return; }
        from = new String[]{l.getLatitude() + "," + l.getLongitude(), "Hier"};
        status = "";
        if (ziel != null) resolveZiel(); else openSearch(PICK_TO);
    }

    /** Haltestellen rund um den Standort als Suchergebnis. */
    void nearby(final String place) {
        run("Suche Haltestellen …", () -> {
            List<String[]> r = new ArrayList<>();
            String err = "";
            try {
                JSONArray a = new JSONArray(get(API + "v1/reverse-geocode?type=STOP&place=" + place));
                for (int i = 0; i < a.length() && r.size() < 8; i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (o.has("id")) r.add(new String[]{o.getString("id"), o.optString("name")});
                }
                if (r.isEmpty()) err = "Nichts in der Nähe";
            } catch (Exception e) { err = "Keine Verbindung"; }
            final String m = err;
            runOnUiThread(() -> {
                found.clear(); found.addAll(r);
                selFound = found.isEmpty() ? -1 : 0;
                status = m;
                fill(); if (!found.isEmpty()) liste.requestFocus();
            });
        });
    }

    /** Koordinaten "lat,lon" statt Haltestellen-ID? */
    static boolean isPlace(String id) { return id.matches("-?[0-9.]+,-?[0-9.]+"); }

    // ---------- Netz ----------

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "MP02-Abfahrten/1.1 (privat)");
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                return out.toString("UTF-8");
            }
        } finally { c.disconnect(); }
    }

    static long iso(String s) {
        if (s == null || s.length() < 19) return 0;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s.substring(0, 19)).getTime();
        } catch (Exception e) { return 0; }
    }

    static String hm(long t) { return new SimpleDateFormat("HH:mm", Locale.GERMANY).format(new Date(t)); }

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    void run(String msg, Runnable job) {
        if (busy) return;
        busy = true;
        status = msg;
        liste.status(msg);
        board.invalidate();
        new Thread(() -> {
            try { job.run(); }
            finally { runOnUiThread(() -> { busy = false; fill(); board.invalidate(); }); } // Sperre erst auf dem UI-Thread freigeben
        }).start();
    }

    void search() {
        final String q = input.getText().toString().trim();
        if (q.length() < 2) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(), 0);
        run("Suche …", () -> {
            List<String[]> r = new ArrayList<>();
            String err = "";
            try {
                JSONArray a = new JSONArray(get(API + "v1/geocode?type=STOP&language=de&text=" + enc(q)));
                for (int i = 0; i < a.length() && r.size() < 12; i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (o.has("id")) r.add(new String[]{o.getString("id"), o.optString("name")});
                }
                if (r.isEmpty()) err = "Nichts gefunden";
            } catch (Exception e) { err = "Keine Verbindung"; }
            final String m = err;
            runOnUiThread(() -> {
                found.clear(); found.addAll(r);
                selFound = found.isEmpty() ? -1 : 0;
                status = m;
                fill(); if (!found.isEmpty()) liste.requestFocus();
            });
        });
    }

    void load() {
        if (stop == null) return;
        final String id = stop[0];
        run(deps.isEmpty() ? "Lade …" : "", () -> {
            List<Dep> r = new ArrayList<>();
            String err = "";
            try {
                JSONObject o = new JSONObject(get(API + "v1/stoptimes?n=40&language=de&stopId=" + enc(id)));
                JSONArray a = o.getJSONArray("stopTimes");
                for (int i = 0; i < a.length(); i++) {
                    JSONObject s = a.getJSONObject(i), p = s.getJSONObject("place");
                    Dep d = new Dep();
                    d.line = s.optString("routeShortName", "");
                    if (d.line.isEmpty()) d.line = s.optString("displayName", "?");
                    d.dir = s.optString("headsign");
                    d.when = iso(p.optString("departure"));
                    d.plan = iso(p.optString("scheduledDeparture"));
                    d.rt = s.optBoolean("realTime");
                    d.cancelled = s.optBoolean("cancelled") || p.optBoolean("cancelled");
                    d.track = p.optString("track", "");
                    if (d.when > 0) r.add(d);
                }
            } catch (Exception e) { err = "Keine Verbindung – alte Daten"; }
            final String m = err;
            runOnUiThread(() -> {
                if (m.isEmpty()) { deps.clear(); deps.addAll(r); loadedAt = System.currentTimeMillis(); }
                status = m;
            });
        });
    }

    static String modeName(String m, String line) {
        if (line != null && !line.isEmpty()) return line;
        switch (m) {
            case "WALK": return "Fuß";
            case "BUS": return "Bus";
            case "TRAM": return "Tram";
            default: return m.isEmpty() ? "?" : m.substring(0, 1) + m.substring(1).toLowerCase(Locale.ROOT);
        }
    }

    // Terminort (Adresse, Ort oder Haltestelle) in einen Zielpunkt umwandeln, dann Verbindungen mit Ankunft vor Terminbeginn.
    void resolveZiel() {
        trips.clear(); selTrip = 0; prevCursor = nextCursor = null;
        to = new String[]{"", ziel};
        show(TRIPS);
        run("Suche Ort …", () -> {
            String[] t = null;
            try {
                // Naehe zum Start bevorzugen, damit "Gewandhaus" das in der eigenen Stadt ist
                String bias = isPlace(from[0]) ? "&placeBias=5&place=" + from[0] : "";
                if (bias.isEmpty()) try {
                    JSONArray s = new JSONArray(get(API + "v1/geocode?type=STOP&text=" + enc(from[1])));
                    if (s.length() > 0) bias = "&placeBias=5&place=" + s.getJSONObject(0).getDouble("lat") + "," + s.getJSONObject(0).getDouble("lon");
                } catch (Exception ignored) { }
                JSONArray a = new JSONArray(get(API + "v1/geocode?language=de&text=" + enc(ziel) + bias));
                if (a.length() > 0) {
                    JSONObject o = a.getJSONObject(0);
                    t = new String[]{o.getDouble("lat") + "," + o.getDouble("lon"), ziel};
                }
            } catch (Exception e) { }
            final String[] r = t;
            runOnUiThread(() -> {
                if (r == null) { status = "Ort nicht gefunden"; return; }
                to = r; h.post(() -> plan(null)); // nach Freigabe der Sperre (laeuft danach in der Warteschlange)
            });
        });
    }

    void plan(final String cursor) {
        if (from == null || to == null) return;
        run(cursor == null ? "Suche Verbindungen …" : "Lade …", () -> {
            List<Trip> r = new ArrayList<>();
            String err = "", pc = null, nc = null;
            try {
                String u = API + "v5/plan?numItineraries=6&language=de&fromPlace=" + enc(from[0]) + "&toPlace=" + enc(to[0]);
                if (cursor != null) u += "&pageCursor=" + enc(cursor);
                else if (arriveAt > 0) {
                    SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
                    f.setTimeZone(TimeZone.getTimeZone("UTC"));
                    u += "&arriveBy=true&time=" + enc(f.format(new Date(arriveAt - 5 * 60000L)));
                }
                JSONObject o = new JSONObject(get(u));
                pc = o.optString("previousPageCursor", null);
                nc = o.optString("nextPageCursor", null);
                JSONArray its = o.getJSONArray("itineraries");
                for (int i = 0; i < its.length(); i++) {
                    JSONObject it = its.getJSONObject(i);
                    Trip t = new Trip();
                    t.start = iso(it.optString("startTime"));
                    t.end = iso(it.optString("endTime"));
                    t.transfers = it.optInt("transfers");
                    JSONArray ls = it.getJSONArray("legs");
                    for (int j = 0; j < ls.length(); j++) {
                        JSONObject l = ls.getJSONObject(j);
                        Leg g = new Leg();
                        g.mode = l.optString("mode");
                        g.line = l.optString("routeShortName", "");
                        g.dir = l.optString("headsign", "");
                        g.from = l.getJSONObject("from").optString("name");
                        g.to = l.getJSONObject("to").optString("name");
                        g.track = l.getJSONObject("from").optString("track", "");
                        g.start = iso(l.optString("startTime"));
                        g.plan = iso(l.optString("scheduledStartTime"));
                        g.end = iso(l.optString("endTime"));
                        g.mins = (int) Math.round(l.optDouble("duration", 0) / 60.0);
                        g.cancelled = l.optBoolean("cancelled");
                        // Sehr kurze Fusswege (Bahnsteigwechsel) weglassen
                        if (g.mode.equals("WALK") && g.mins < 2 && j > 0 && j < ls.length() - 1) continue;
                        t.legs.add(g);
                    }
                    if (!t.legs.isEmpty()) {
                        for (Leg g : t.legs) if (!g.mode.equals("WALK")) { t.plan = g.plan; break; }
                        r.add(t);
                    }
                }
                if (r.isEmpty()) err = "Keine Verbindung gefunden";
            } catch (Exception e) { err = "Keine Verbindung zum Dienst"; }
            final String m = err, p = pc, n = nc;
            runOnUiThread(() -> {
                if (!r.isEmpty()) { trips.clear(); trips.addAll(r); selTrip = 0; prevCursor = p; nextCursor = n; }
                status = m;
            });
        });
    }

    // ---------- Tasten ----------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        // In der Suche gehen Buchstaben ins Eingabefeld; Pfeil runter springt in die Liste.
        if (screen == SEARCH && input.hasFocus() && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            if (c == KeyEvent.KEYCODE_DPAD_DOWN && !found.isEmpty()) { liste.requestFocus(); if (selFound < 0) selFound = 0; fill(); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) { search(); return true; }
            if (c == KeyEvent.KEYCODE_BACK && !favs.isEmpty()) { show(FAVS); return true; }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int c, KeyEvent ev) {
        switch (screen) {
            case FAVS:
                if (c != KeyEvent.KEYCODE_0) confirmDelete = false;
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); selFav = liste.selected(); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); selFav = liste.selected(); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                        if (selFav == 0) openSearch(PICK_FROM);
                        else { stop = favs.get(selFav - 1); deps.clear(); scroll = 0; show(BOARD); load(); }
                        break;
                    case KeyEvent.KEYCODE_POUND: openSearch(PICK_FAV); break;
                    case KeyEvent.KEYCODE_0:
                        if (selFav > 0) {
                            if (confirmDelete) { favs.remove(selFav - 1); writeFavs(); selFav = Math.max(0, selFav - 1); confirmDelete = false; status = "Entfernt"; }
                            else { confirmDelete = true; status = "Nochmal 0 zum Entfernen"; }
                        }
                        break;
                    default: return super.onKeyDown(c, ev);
                }
                break;
            case BOARD:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: scroll = Math.max(0, scroll - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: scroll = Math.min(Math.max(0, deps.size() - 1), scroll + 1); break;
                    case KeyEvent.KEYCODE_STAR: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: load(); break;
                    case KeyEvent.KEYCODE_BACK: show(FAVS); break;
                    default: return super.onKeyDown(c, ev);
                }
                break;
            case SEARCH:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (liste.selected() == 0) { selFound = -1; input.requestFocus(); } else { liste.move(-1); selFound = liste.selected(); }
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); selFound = liste.selected(); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                        if (selFound >= 0 && selFound < found.size()) picked(found.get(selFound));
                        break;
                    case KeyEvent.KEYCODE_BACK:
                        if (favs.isEmpty()) return super.onKeyDown(c, ev);
                        show(FAVS);
                        break;
                    default: return super.onKeyDown(c, ev);
                }
                break;
            case TRIPS:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); selTrip = liste.selected(); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); selTrip = liste.selected(); return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (selTrip < trips.size()) { scroll = 0; show(TRIP); } break;
                    case KeyEvent.KEYCODE_4: if (prevCursor != null) plan(prevCursor); break;
                    case KeyEvent.KEYCODE_6: if (nextCursor != null) plan(nextCursor); break;
                    case KeyEvent.KEYCODE_STAR: plan(null); break;
                    case KeyEvent.KEYCODE_5: { String[] x = from; from = to; to = x; plan(null); break; } // Rueckfahrt
                    case KeyEvent.KEYCODE_BACK: show(FAVS); break;
                    default: return super.onKeyDown(c, ev);
                }
                break;
            case TRIP:
                switch (c) {
                    case KeyEvent.KEYCODE_DPAD_UP: scroll = Math.max(0, scroll - 1); break;
                    case KeyEvent.KEYCODE_DPAD_DOWN: scroll++; break;
                    case KeyEvent.KEYCODE_BACK: show(TRIPS); break;
                    default: return super.onKeyDown(c, ev);
                }
                break;
        }
        if (screen == FAVS || screen == SEARCH || screen == TRIPS) fill();
        board.invalidate();
        return true;
    }

    // ---------- Zeichnen ----------

    final class Board extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        Board(Context c) { super(c); setFocusable(true); setDefaultFocusHighlightEnabled(false); setFocusableInTouchMode(true); }

        String fit(String s, float w) {
            if (s == null) return "";
            if (p.measureText(s) <= w) return s;
            int n = p.breakText(s, true, Math.max(0, w - p.measureText("…")), null);
            return s.substring(0, n) + "…";
        }

        void text(Canvas c, String s, float x, float y, float size, int col, Typeface t, float maxW) {
            p.setTypeface(t); p.setTextSize(size * k); p.setColor(col);
            c.drawText(fit(s, maxW), x, y, p);
        }

        float textW(String s, float size, Typeface t) { p.setTypeface(t); p.setTextSize(size * k); return p.measureText(s); }

        /** Linie als umrandetes Kaestchen, gibt die Breite zurueck. */
        float badge(Canvas c, String line, float x, float y, boolean off) {
            p.setTypeface(bold); p.setTextSize(15 * k);
            if (line.length() > 6) line = line.substring(0, 6);
            float lw = Math.max(34 * k, p.measureText(line) + 10);
            r.set(x, y - 16 * k, x + lw, y + 5 * k);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); p.setColor(off ? FAINT : Punkt.FG);
            c.drawRoundRect(r, 4, 4, p);
            p.setStyle(Paint.Style.FILL);
            c.drawText(line, x + (lw - p.measureText(line)) / 2, y, p);
            return lw;
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            float w = getWidth();
            if (screen == BOARD) { board(c, w); return; }
            if (screen == TRIPS) { trips(c, w); return; }
            if (screen == TRIP) { trip(c, w); return; }
            List<String[]> list;
            int sel;
            float top;
            if (screen == FAVS) {
                list = new ArrayList<>();
                list.add(new String[]{"", "Verbindung suchen"});
                list.addAll(favs);
                sel = selFav;
                text(c, "Abfahrten", 44, 30 * k, 24, Punkt.FG, font, w - 56);
                top = 40 * k;
            } else {
                list = found; sel = selFound; top = 4;
                if (found.isEmpty() && status.isEmpty()) text(c, "Name eingeben, dann Punkt", 44, 30 * k, 15, Punkt.DIM, font, w - 56);
            }
            int rowH = (int) (34 * k), vis = Math.max(1, (int) ((getHeight() - top - 18) / rowH));
            int first = Math.max(0, Math.min(sel - vis / 2, list.size() - vis));
            for (int i = first; i < list.size() && i < first + vis; i++) {
                float y = top + (i - first) * rowH + 24 * k;
                boolean on = i == sel;
                boolean action = screen == FAVS && i == 0;
                text(c, list.get(i)[1], 44, y, on ? 21 : 18, on ? Punkt.FG : Punkt.DIM, action ? bold : font, w - 56);
                if (on) { p.setColor(Punkt.FG); c.drawCircle(26, y - 7 * k, 4, p); }
            }
            if (!status.isEmpty()) text(c, status, 44, getHeight() - 6, 14, Punkt.DIM, font, w - 56);
        }

        void board(Canvas c, float w) {
            text(c, stop[1], 44, 28 * k, 21, Punkt.FG, font, w - 56);
            long now = System.currentTimeMillis();
            String head = status.isEmpty() ? (loadedAt > 0 ? "Stand " + hm(loadedAt) : "") : status;
            text(c, head, 44, 46 * k, 13, Punkt.DIM, font, w - 56);
            int rowH = (int) (32 * k);
            float top = 56 * k;
            int vis = Math.max(1, (int) ((getHeight() - top) / rowH));
            List<Dep> live = new ArrayList<>();
            for (Dep d : deps) if (d.when > now - 30000) live.add(d);
            int first = Math.min(scroll, Math.max(0, live.size() - vis));
            for (int i = first; i < live.size() && i < first + vis; i++) {
                Dep d = live.get(i);
                float y = top + (i - first) * rowH + 22 * k;
                float lw = badge(c, d.line, 10, y, d.cancelled);
                long min = Math.round((d.when - now) / 60000.0);
                String t = d.cancelled ? "fällt aus" : min <= 0 ? "jetzt" : min < 60 ? min + " min" : hm(d.when);
                float tw = textW(t, 17, font);
                text(c, t, w - 10 - tw, y, 17, d.cancelled ? Punkt.DIM : Punkt.FG, font, tw + 1);
                long late = d.plan > 0 ? Math.round((d.when - d.plan) / 60000.0) : 0;
                float lateW = 0;
                if (!d.cancelled && late >= 1) {
                    String l = "+" + late;
                    lateW = textW(l, 13, bold) + 6;
                    text(c, l, w - 10 - tw - lateW, y, 13, Punkt.FG, bold, lateW);
                }
                String dir = d.dir + (d.track.isEmpty() ? "" : " · Gl. " + d.track);
                text(c, dir, 18 + lw, y, 16, d.cancelled ? FAINT : Punkt.DIM, font, w - 28 - lw - tw - lateW - 8);
            }
            if (live.isEmpty() && !busy && status.isEmpty()) text(c, "Keine Abfahrten", 44, 90 * k, 18, Punkt.DIM, font, w - 56);
        }

        void trips(Canvas c, float w) {
            text(c, from[1] + " → " + to[1], 10, 22 * k, 16, Punkt.FG, font, w - 20);
            text(c, status.isEmpty() ? (Punkt.hinweiseAn(getContext()) ? "4 früher · 6 später · 5 Rückfahrt" : "") : status, 10, 40 * k, 13, Punkt.DIM, font, w - 20);
            int rowH = (int) (44 * k);
            float top = 48 * k;
            int vis = Math.max(1, (int) ((getHeight() - top) / rowH));
            int first = Math.max(0, Math.min(selTrip - vis / 2, trips.size() - vis));
            for (int i = first; i < trips.size() && i < first + vis; i++) {
                Trip t = trips.get(i);
                boolean on = i == selTrip;
                float y = top + (i - first) * rowH + 20 * k;
                long dur = (t.end - t.start) / 60000;
                String head = hm(t.start) + " – " + hm(t.end);
                text(c, head, 24, y, on ? 19 : 17, on ? Punkt.FG : Punkt.DIM, on ? bold : font, w - 30);
                long late = t.plan > 0 ? Math.round((firstRide(t) - t.plan) / 60000.0) : 0;
                String right = (dur >= 60 ? dur / 60 + " h " + dur % 60 + " min" : dur + " min") + (late >= 1 ? "  +" + late : "");
                float rw = textW(right, 14, font);
                text(c, right, w - 10 - rw, y, 14, on ? Punkt.FG : Punkt.DIM, font, rw + 1);
                StringBuilder sb = new StringBuilder();
                for (Leg g : t.legs) {
                    if (g.mode.equals("WALK")) continue;
                    if (sb.length() > 0) sb.append(" › ");
                    sb.append(modeName(g.mode, g.line));
                }
                if (sb.length() == 0) sb.append("Fußweg");
                sb.append(t.transfers == 0 ? " · direkt" : " · " + t.transfers + "× umsteigen");
                text(c, sb.toString(), 24, y + 19 * k, 13, on ? Punkt.DIM : FAINT, font, w - 34);
                if (on) { p.setColor(Punkt.FG); c.drawCircle(12, y - 6 * k, 3.5f, p); }
            }
        }

        long firstRide(Trip t) { for (Leg g : t.legs) if (!g.mode.equals("WALK")) return g.start; return t.start; }

        void trip(Canvas c, float w) {
            if (selTrip >= trips.size()) return;
            Trip t = trips.get(selTrip);
            text(c, hm(t.start) + " – " + hm(t.end) + "  " + to[1], 10, 22 * k, 16, Punkt.FG, font, w - 20);
            // Jeder Abschnitt: Zeit + Linie + Richtung, darunter Einstieg/Gleis und Ausstieg
            List<String[]> lines = new ArrayList<>(); // {zeit, linie, text, art}
            for (Leg g : t.legs) {
                if (g.mode.equals("WALK")) {
                    lines.add(new String[]{hm(g.start), "", "Fußweg " + Math.max(1, g.mins) + " min bis " + g.to, "w"});
                    continue;
                }
                long late = g.plan > 0 ? Math.round((g.start - g.plan) / 60000.0) : 0;
                lines.add(new String[]{hm(g.start) + (late >= 1 ? " +" + late : ""), modeName(g.mode, g.line), (g.cancelled ? "FÄLLT AUS · " : "") + g.dir, "r"});
                lines.add(new String[]{"", "", "ab " + g.from + (g.track.isEmpty() ? "" : ", Gl. " + g.track), "d"});
                lines.add(new String[]{hm(g.end), "", "an " + g.to, "d"});
            }
            int rowH = (int) (24 * k);
            float top = 30 * k;
            int vis = Math.max(1, (int) ((getHeight() - top) / rowH));
            scroll = Math.min(scroll, Math.max(0, lines.size() - vis));
            float tx = 64 * k;
            for (int i = scroll; i < lines.size() && i < scroll + vis; i++) {
                String[] l = lines.get(i);
                float y = top + (i - scroll) * rowH + 18 * k;
                text(c, l[0], 6, y, 14, l[3].equals("r") ? Punkt.FG : Punkt.DIM, l[3].equals("r") ? bold : font, tx - 8);
                float x = tx;
                if (!l[1].isEmpty()) x += badge(c, l[1], tx, y, false) + 6;
                text(c, l[2], x, y, l[3].equals("r") ? 16 : 14, l[3].equals("r") ? Punkt.FG : Punkt.DIM, font, w - x - 8);
            }
        }
    }
}
