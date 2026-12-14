package de.schlenstedt.mp02.karte;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Ortung;
import de.schlenstedt.mp02.ui.Punkt;
import de.schlenstedt.mp02.ui.Zuhause;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Karte und Fusswege im Punkt-Stil.
 * Dunkle Karte (Esri Dark Gray Canvas), eigener Standort als weisser Punkt, Weg als weisse Linie,
 * unten die naechste Anweisung. GPS laeuft nur, solange die Karte offen ist.
 * Tasten: Pfeile, 2/8, 4/6 = verschieben · 1/3 = kleiner/groesser · 5 = zu mir · # = Ort suchen ·
 * Punkt = Weg als Liste (ohne Weg: suchen) · 0 zweimal = Weg loeschen · Zurueck = Karte bzw. Ende.
 * Kacheln: ein Lade-Thread, neueste Anfrage zuerst, begrenzte Warteschlange; nicht mehr sichtbare Kacheln werden
 * uebersprungen, fehlgeschlagene erst nach einer Pause (1 min, dann laenger) erneut versucht.
 */
public class MainActivity extends Activity implements LocationListener {
    static final String UA = "MP02Rebirth/0.1 (+https://github.com/moschle/mp02-rebirth)";
    static final String ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/%s/MapServer/tile/%d/%d/%d";
    static final int KARTE = 0, SUCHE = 1, TREFFER = 2, WEG = 3;

    double lat = 51.3397, lon = 12.3731; // Start: Leipzig, danach letzter Ausschnitt
    int z = 15, modus = KARTE;
    boolean folgen = true;
    Location ich;
    double[] ziel; String zielName;
    final List<double[]> route = new ArrayList<>();
    final List<Schritt> schritte = new ArrayList<>();
    int schritt;
    long letzteNeuberechnung;
    boolean ladeWeg, loeschen;
    volatile boolean zu; // Activity beendet: nichts mehr starten
    String meldung = "";
    Runnable ortungAus; // laufende Ortung abbrechen

    SharedPreferences prefs;
    LocationManager lm;
    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService pool = Executors.newSingleThreadExecutor(); // Suche und Weg
    final LruCache<String, Bitmap> cache = new LruCache<>(40);
    final Set<String> laedt = Collections.synchronizedSet(new HashSet<String>());
    final Map<String, long[]> fehler = new HashMap<>(); // Kachel -> {nicht vor (uptime), Pause in ms}; nur im UI-Thread
    volatile Set<String> sichtbar = new HashSet<>();
    long kachelnAb; // kurz nach dem Start keine Kacheln laden (GPS, WLAN-Suche und Kacheln nicht alle zugleich)
    final Runnable spaeter = () -> MainActivity.this.karte.invalidate();
    // Kacheln: ein Thread, neueste zuerst (LIFO), hoechstens 12 warten – aeltere fallen heraus
    final LinkedBlockingDeque<Runnable> warte = new LinkedBlockingDeque<Runnable>() {
        @Override public boolean offer(Runnable r) {
            while (size() >= 12) { Runnable alt = pollLast(); if (alt instanceof Lade) laedt.remove(((Lade) alt).k); }
            return offerFirst(r);
        }
    };
    final ThreadPoolExecutor kachelPool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, warte);
    File kacheln;

    Karte karte; Punkt.Liste liste; Eingabe eingabe; LinearLayout suchBox;

    static final class Schritt {
        final String text; final double lat, lon, m;
        Schritt(String t, double la, double lo, double m) { text = t; lat = la; lon = lo; this.m = m; }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        prefs = getSharedPreferences("karte", MODE_PRIVATE);
        lat = Double.longBitsToDouble(prefs.getLong("lat", Double.doubleToLongBits(lat)));
        lon = Double.longBitsToDouble(prefs.getLong("lon", Double.doubleToLongBits(lon)));
        z = Math.min(16, prefs.getInt("z", z));
        kacheln = new File(getCacheDir(), "esri");
        kacheln.mkdirs();
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);

        karte = new Karte(this);
        liste = new Punkt.Liste(this);
        eingabe = new Eingabe(this, "Ort oder Adresse");
        eingabe.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        eingabe.setOnEditorActionListener((v, a, e) -> { suchen(); return true; });
        suchBox = new LinearLayout(this);
        suchBox.setOrientation(LinearLayout.VERTICAL);
        suchBox.setPadding(Punkt.ROW_X - 4, 8, 16, 0);
        suchBox.addView(eingabe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout root = new FrameLayout(this);
        root.addView(karte);
        root.addView(liste);
        root.addView(suchBox);
        setContentView(root);
        zeige(KARTE);
        // Von aussen (Kalender: Ort eines Termins): Extra „suche“ sucht gleich nach diesem Ort
        String suche = getIntent() == null ? null : getIntent().getStringExtra("suche");
        if (suche != null && !suche.trim().isEmpty()) {
            getIntent().removeExtra("suche");
            zeige(SUCHE);
            eingabe.setText(suche.trim());
            suchen();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        Punkt.fenster(this);
        karte.invalidate(); liste.invalidate();
        kachelnAb = android.os.SystemClock.uptimeMillis() + 1000;
        if (meldung.startsWith("GPS") || meldung.startsWith("Kein Zugriff")) meldung = "";
        try {
            Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null && System.currentTimeMillis() - l.getTime() < 10 * 60000L) onLocationChanged(l);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 3, this);
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) meldung = "GPS ist aus · Einstellungen › Standort";
        } catch (SecurityException | IllegalArgumentException e) { meldung = "Kein Zugriff auf GPS"; } // bleibt stehen, wird nicht ueberschrieben
        if (ich == null) { // gerade erst von Wetter oder Abfahrten bestimmt: gleich zeigen, ohne neue Ortung
            Location g = Ortung.letzte(10 * 60000L);
            if (g != null) onLocationChanged(g);
        }
        if (ich == null && ortungAus == null) ortungAus = Ortung.finden(this, (l, f) -> { ortungAus = null; if (l != null && ich == null) onLocationChanged(l); });
    }

    @Override protected void onPause() {
        super.onPause();
        lm.removeUpdates(this); // kein GPS im Hintergrund
        if (ortungAus != null) { ortungAus.run(); ortungAus = null; }
        h.removeCallbacks(spaeter);
        prefs.edit().putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).putInt("z", z).apply();
    }

    @Override protected void onDestroy() {
        zu = true;
        if (ortungAus != null) { ortungAus.run(); ortungAus = null; }
        lm.removeUpdates(this);
        h.removeCallbacksAndMessages(null);
        pool.shutdownNow(); kachelPool.shutdownNow();
        super.onDestroy();
    }

    // ---------- Standort ----------

    @Override public void onLocationChanged(Location l) {
        if (zu || l == null) return;
        ich = l;
        if (LocationManager.GPS_PROVIDER.equals(l.getProvider())) Ortung.merken(l); // fuer Wetter und Abfahrten (hoechstens einmal je Minute)
        if (folgen) { lat = l.getLatitude(); lon = l.getLongitude(); }
        if (meldung.startsWith("Sucht dich")) meldung = "";
        if (!schritte.isEmpty()) fuehren();
        else if (ziel != null && route.isEmpty() && System.currentTimeMillis() - letzteNeuberechnung > 60000) weg(); // ohne Weg hoechstens jede Minute
        karte.invalidate();
    }
    @Override public void onStatusChanged(String p, int s, Bundle e) { }
    @Override public void onProviderEnabled(String p) { if (meldung.startsWith("GPS")) { meldung = ""; karte.invalidate(); } }
    @Override public void onProviderDisabled(String p) { meldung = "GPS ist aus"; karte.invalidate(); }

    /** Naechste Anweisung bestimmen; vom Weg abgekommen -> neu berechnen (hoechstens jede Minute). */
    void fuehren() {
        if (schritt < schritte.size() - 1) {
            Schritt s = schritte.get(schritt);
            if (abstand(ich.getLatitude(), ich.getLongitude(), s.lat, s.lon) < 20) {
                schritt++;
                try { ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE)); } catch (Exception ignored) { }
            }
        }
        double min = Double.MAX_VALUE;
        for (double[] p : route) min = Math.min(min, abstand(ich.getLatitude(), ich.getLongitude(), p[0], p[1]));
        if (min > 80 && ziel != null && System.currentTimeMillis() - letzteNeuberechnung > 60000) weg();
    }

    static double abstand(double a, double b, double c, double d) {
        float[] r = new float[1];
        Location.distanceBetween(a, b, c, d, r);
        return r[0];
    }

    // ---------- Ansichten ----------

    void zeige(int m) {
        modus = m;
        suchBox.setVisibility(m == SUCHE ? View.VISIBLE : View.GONE);
        liste.setVisibility(m == KARTE ? View.GONE : View.VISIBLE);
        karte.setVisibility(m == KARTE ? View.VISIBLE : View.GONE);
        liste.hint = ""; liste.status("");
        loeschen = false;
        if (m == SUCHE) {
            liste.set(new ArrayList<Punkt.Item>(), 0);
            eingabe.requestFocus();
        } else {
            eingabe.hideKeyboard();
            (m == KARTE ? karte : liste).requestFocus();
        }
        if (m == WEG) wegListe(schritt);
        karte.invalidate();
    }

    /** Liste der Schritte; das Item traegt den Schritt selbst (bleibt gueltig, auch wenn der Weg neu berechnet wird). */
    void wegListe(int auswahl) {
        List<Punkt.Item> it = new ArrayList<>();
        for (Schritt s : schritte) it.add(new Punkt.Item(s.text, s.m > 0 ? meter(s.m) : null, s));
        liste.set(it, Math.min(auswahl, Math.max(0, it.size() - 1)));
    }

    static String meter(double m) {
        return m < 1000 ? Math.round(m / 10) * 10 + " m" : String.format(Locale.GERMANY, "%.1f km", m / 1000);
    }

    // ---------- Suche (Nominatim) ----------

    void suchen() {
        final String q = eingabe.getText().toString().trim();
        if (q.isEmpty() || zu) return;
        eingabe.hideKeyboard();
        liste.status("Sucht …");
        final double la = ich != null ? ich.getLatitude() : lat, lo = ich != null ? ich.getLongitude() : lon;
        pool.execute(() -> {
            final List<Punkt.Item> it = new ArrayList<>();
            String f = "";
            try {
                String box = (lo - 0.5) + "," + (la + 0.3) + "," + (lo + 0.5) + "," + (la - 0.3);
                JSONArray a = new JSONArray(text(get("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&accept-language=de&viewbox="
                    + box + "&q=" + URLEncoder.encode(q, "UTF-8"))));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String[] teile = o.getString("display_name").split(", ");
                    String name = o.optString("name", "");
                    if (name.isEmpty()) name = teile[0];
                    String rest = teile.length > 1 ? teile[1] + (teile.length > 2 ? ", " + teile[2] : "") : "";
                    double pla = o.getDouble("lat"), plo = o.getDouble("lon");
                    it.add(new Punkt.Item(name, meter(abstand(la, lo, pla, plo)) + " · " + rest, new Object[]{pla, plo, name}));
                }
                if (it.isEmpty()) f = "Nichts gefunden";
            } catch (Exception e) { f = "Keine Verbindung"; }
            final String fehler = f;
            h.post(() -> { if (zu) return; zeige(TREFFER); liste.set(it, 0); liste.status(fehler); });
        });
    }

    // ---------- Zuhause (gemeinsam mit Abfahrten: /sdcard/MP02/zuhause.txt) ----------

    /** 0 auf einem Suchtreffer: als Zuhause speichern. */
    void zuhauseMerken(Punkt.Item it) {
        if (it == null || !(it.tag instanceof Object[])) return;
        Object[] t = (Object[]) it.tag;
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
            liste.status("Speicher erlauben, dann nochmal 0");
            return;
        }
        boolean ok = Zuhause.speichern((String) t[2], (Double) t[0], (Double) t[1]);
        liste.status(ok ? "Zuhause gespeichert" : "Speichern nicht möglich");
    }

    /** 0 auf der Karte (ohne Weg): Fussweg zur gespeicherten Adresse. */
    void nachHause() {
        Zuhause z = Zuhause.lesen();
        if (z == null) { meldung = "Zuhause fehlt: Ort suchen, dann 0"; karte.invalidate(); return; }
        waehle(new Object[]{z.lat, z.lon, "Zuhause"});
    }

    void waehle(Object[] t) {
        ziel = new double[]{(Double) t[0], (Double) t[1]};
        zielName = (String) t[2];
        lat = ziel[0]; lon = ziel[1]; folgen = false;
        route.clear(); schritte.clear();
        zeige(KARTE);
        if (ich != null) weg(); else { meldung = "Sucht dich … dann folgt der Weg"; karte.invalidate(); }
    }

    // ---------- Fussweg (OSRM auf dem Server von OpenStreetMap Deutschland) ----------

    void weg() {
        if (zu || ich == null || ziel == null || ladeWeg) return;
        ladeWeg = true;
        letzteNeuberechnung = System.currentTimeMillis();
        meldung = "Berechnet Weg …"; karte.invalidate();
        final double la = ich.getLatitude(), lo = ich.getLongitude(), zla = ziel[0], zlo = ziel[1];
        pool.execute(() -> {
            final List<double[]> r = new ArrayList<>();
            final List<Schritt> s = new ArrayList<>();
            String f = "";
            try {
                JSONObject o = new JSONObject(text(get(String.format(Locale.ROOT,
                    "https://routing.openstreetmap.de/routed-foot/route/v1/foot/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
                    lo, la, zlo, zla))));
                JSONObject rt = o.getJSONArray("routes").getJSONObject(0);
                JSONArray g = rt.getJSONObject("geometry").getJSONArray("coordinates");
                for (int i = 0; i < g.length(); i++) r.add(new double[]{g.getJSONArray(i).getDouble(1), g.getJSONArray(i).getDouble(0)});
                JSONArray st = rt.getJSONArray("legs").getJSONObject(0).getJSONArray("steps");
                for (int i = 0; i < st.length(); i++) {
                    JSONObject x = st.getJSONObject(i), m = x.getJSONObject("maneuver");
                    JSONArray p = m.getJSONArray("location");
                    s.add(new Schritt(anweisung(m.optString("type"), m.optString("modifier"), x.optString("name")),
                        p.getDouble(1), p.getDouble(0), x.optDouble("distance", 0)));
                }
                f = meter(rt.optDouble("distance")) + " · " + Math.max(1, Math.round(rt.optDouble("duration") / 60)) + " min zu Fuß";
            } catch (Exception e) { f = "Kein Weg gefunden"; }
            final String ergebnis = f;
            h.post(() -> {
                ladeWeg = false;
                if (zu) return;
                if (!r.isEmpty()) {
                    route.clear(); route.addAll(r); schritte.clear(); schritte.addAll(s); schritt = s.size() > 1 ? 1 : 0;
                    if (modus == WEG) wegListe(liste.selected()); // offene Liste passt zum neuen Weg
                }
                meldung = ergebnis;
                karte.invalidate();
            });
        });
    }

    static String anweisung(String typ, String mod, String name) {
        String wohin;
        switch (mod) {
            case "left": wohin = "links"; break;
            case "right": wohin = "rechts"; break;
            case "slight left": wohin = "halblinks"; break;
            case "slight right": wohin = "halbrechts"; break;
            case "sharp left": wohin = "scharf links"; break;
            case "sharp right": wohin = "scharf rechts"; break;
            case "uturn": wohin = "umkehren"; break;
            default: wohin = "geradeaus";
        }
        String auf = name == null || name.isEmpty() ? "" : " – " + name;
        switch (typ) {
            case "depart": return "Los" + auf;
            case "arrive": return "Ziel erreicht";
            case "roundabout": case "rotary": return "Im Kreisel" + auf;
            default: return Character.toUpperCase(wohin.charAt(0)) + wohin.substring(1) + auf;
        }
    }

    // ---------- Netz ----------

    static HttpURLConnection get(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setRequestProperty("User-Agent", UA);
        c.setConnectTimeout(8000); c.setReadTimeout(12000);
        if (c.getResponseCode() != 200) { c.disconnect(); throw new Exception("HTTP " + c.getResponseCode()); }
        return c;
    }

    static byte[] lies(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }

    static byte[] bytes(HttpURLConnection c) throws Exception {
        try (InputStream in = c.getInputStream()) { return lies(in); } finally { c.disconnect(); }
    }

    static String text(HttpURLConnection c) throws Exception { return new String(bytes(c), "UTF-8"); }

    /** Esri Dark Gray Canvas (frei, ohne Schluessel): Grundkarte und Strassennamen als zwei PNG.
     *  Beide werden so gespeichert, wie sie kommen (kein Neu-Kodieren), und einmal zu einem Bild verschmolzen. */
    Bitmap esri(int z, int x, int y, File grund, File namen) throws Exception {
        byte[] g = bytes(get(String.format(Locale.ROOT, ESRI, "World_Dark_Gray_Base", z, y, x)));
        Bitmap b = dekodiere(g);
        if (b == null) throw new Exception("Kachel kaputt");
        try {
            byte[] r = bytes(get(String.format(Locale.ROOT, ESRI, "World_Dark_Gray_Reference", z, y, x)));
            Bitmap n = BitmapFactory.decodeByteArray(r, 0, r.length);
            if (n != null) {
                new Canvas(b).drawBitmap(n, 0, 0, null); n.recycle();
                schreibe(namen, r); schreibe(grund, g); // nur vollstaendige Kacheln auf Dauer speichern
            }
        } catch (Exception ignored) { } // ohne Namen ist die Karte trotzdem brauchbar (dann nur im Speicher)
        return b;
    }

    static Bitmap dekodiere(byte[] d) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true; o.inPreferredConfig = Bitmap.Config.ARGB_8888; // direkt beschreibbar, keine Kopie
        return BitmapFactory.decodeByteArray(d, 0, d.length, o);
    }

    static Bitmap dekodiere(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true; o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    static void schreibe(File f, byte[] d) {
        File t = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(d); } catch (Exception e) { t.delete(); return; }
        if (!t.renameTo(f)) t.delete();
    }

    /** Ladeauftrag fuer eine Kachel; laeuft im Kachel-Thread. */
    final class Lade implements Runnable {
        final String k; final int z, x, y;
        Lade(String k, int z, int x, int y) { this.k = k; this.z = z; this.x = x; this.y = y; }
        @Override public void run() {
            Bitmap bm = null;
            try {
                if (zu || !sichtbar.contains(k)) return; // inzwischen weggeschoben oder anderer Zoom: nicht laden
                File g = new File(kacheln, k + "_g.png"), n = new File(kacheln, k + "_n.png");
                if (g.exists() && System.currentTimeMillis() - g.lastModified() < 30L * 86400000L) {
                    bm = dekodiere(g);
                    if (bm != null && n.exists()) {
                        Bitmap nb = BitmapFactory.decodeFile(n.getPath());
                        if (nb != null) { new Canvas(bm).drawBitmap(nb, 0, 0, null); nb.recycle(); }
                    }
                }
                if (bm == null) bm = esri(z, x, y, g, n);
            } catch (Exception ignored) { bm = null;
            } finally {
                final Bitmap fb = bm;
                if (!zu) h.post(() -> geladen(k, fb));
                else laedt.remove(k);
            }
        }
    }

    /** Im UI-Thread: Ergebnis eintragen. Nur bei Erfolg neu zeichnen; Fehler merken und erst spaeter erneut versuchen. */
    void geladen(String k, Bitmap b) {
        laedt.remove(k);
        if (b != null) {
            fehler.remove(k);
            cache.put(k, b);
            if (sichtbar.contains(k)) karte.invalidate();
        } else if (sichtbar.contains(k)) { // uebersprungene (unsichtbare) Kacheln zaehlen nicht als Fehler
            long[] f = fehler.get(k);
            long pause = f == null ? 60000 : Math.min(300000, f[1] * 2); // 1 min, 2 min, 4 min, dann 5 min
            fehler.put(k, new long[]{android.os.SystemClock.uptimeMillis() + pause, pause});
            if (fehler.size() > 200) fehler.clear();
        }
    }

    /** Kachel aus Speicher, sonst im Hintergrund aus Datei (hoechstens 30 Tage alt) oder Netz holen. */
    Bitmap kachel(final int z, final int x, final int y) {
        final String k = z + "_" + x + "_" + y;
        Bitmap b = cache.get(k);
        if (b != null || zu) return b;
        long jetzt = android.os.SystemClock.uptimeMillis();
        long[] f = fehler.get(k);
        if (f != null && jetzt < f[0]) return null; // fehlgeschlagen: Pause abwarten, nicht bei jedem Zeichnen neu
        if (jetzt < kachelnAb) { h.removeCallbacks(spaeter); h.postAtTime(spaeter, kachelnAb); return null; }
        if (!laedt.add(k)) return null;
        try { kachelPool.execute(new Lade(k, z, x, y)); } catch (Exception e) { laedt.remove(k); }
        return null;
    }

    // ---------- Tasten ----------

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (modus == SUCHE) {
            if (c == KeyEvent.KEYCODE_BACK) { zeige(KARTE); return true; }
            if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) { suchen(); return true; }
            return super.onKeyDown(c, e);
        }
        if (modus == TREFFER || modus == WEG) {
            switch (c) {
                case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                    Punkt.Item it = liste.current();
                    if (it == null) return true;
                    if (modus == TREFFER) waehle((Object[]) it.tag);
                    else { Schritt s = (Schritt) it.tag; lat = s.lat; lon = s.lon; folgen = false; zeige(KARTE); }
                    return true;
                case KeyEvent.KEYCODE_BACK: zeige(KARTE); return true;
                case KeyEvent.KEYCODE_POUND: zeige(SUCHE); return true;
                case KeyEvent.KEYCODE_0: // Treffer als Zuhause merken (wie die gemerkten Haltestellen in Abfahrten)
                    if (modus == TREFFER) zuhauseMerken(liste.current());
                    return true;
            }
            return super.onKeyDown(c, e);
        }
        double d = 80;
        if (c != KeyEvent.KEYCODE_0 && loeschen) { loeschen = false; if (meldung.startsWith("Nochmal 0")) meldung = ""; }
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_2: schiebe(0, -d); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_8: schiebe(0, d); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_4: schiebe(-d, 0); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_6: schiebe(d, 0); return true;
            case KeyEvent.KEYCODE_1: z = Math.max(4, z - 1); karte.invalidate(); return true;
            case KeyEvent.KEYCODE_3: z = Math.min(16, z + 1); karte.invalidate(); return true;
            case KeyEvent.KEYCODE_5:
                folgen = true;
                if (ich != null) { lat = ich.getLatitude(); lon = ich.getLongitude(); } else meldung = "Sucht dich …";
                karte.invalidate(); return true;
            case KeyEvent.KEYCODE_POUND: zeige(SUCHE); return true;
            case KeyEvent.KEYCODE_0: // ohne Weg: Fussweg nach Hause; mit Weg: loeschen wie ueberall mit 0 zweimal
                if (ziel == null && route.isEmpty()) { nachHause(); return true; }
                if (!loeschen) { loeschen = true; meldung = "Nochmal 0 = Weg löschen"; karte.invalidate(); return true; }
                loeschen = false; ziel = null; zielName = null; route.clear(); schritte.clear(); meldung = ""; karte.invalidate(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: zeige(schritte.isEmpty() ? SUCHE : WEG); return true;
        }
        return super.onKeyDown(c, e);
    }

    void schiebe(double dx, double dy) {
        folgen = false;
        double w = 256 * Math.pow(2, z);
        double x = lonX(lon, w) + dx, y = latY(lat, w) + dy;
        lon = x / w * 360 - 180;
        lat = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / w))));
        karte.invalidate();
    }

    static double lonX(double lon, double w) { return (lon + 180) / 360 * w; }
    static double latY(double lat, double w) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * w;
    }

    // ---------- Zeichnen ----------

    final class Karte extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), bild = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Path linie = new Path();
        final float k;

        Karte(Context c) {
            super(c);
            k = Punkt.scale(c);
            setFocusable(true);
            setDefaultFocusHighlightEnabled(false);
            p.setTypeface(Punkt.FONT);
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Punkt.BG);
            int W = getWidth(), H = getHeight();
            double n = Math.pow(2, z), w = 256 * n;
            double ox = lonX(lon, w) - W / 2.0, oy = latY(lat, w) - H / 2.0;
            int x0 = (int) Math.floor(ox / 256), x1 = (int) Math.floor((ox + W) / 256);
            int y0 = (int) Math.floor(oy / 256), y1 = (int) Math.floor((oy + H) / 256);
            Set<String> jetzt = new HashSet<>();
            for (int tx = x0; tx <= x1; tx++)
                for (int ty = y0; ty <= y1; ty++)
                    if (ty >= 0 && ty < n) jetzt.add(z + "_" + (int) (((tx % n) + n) % n) + "_" + ty);
            sichtbar = jetzt; // der Lade-Thread ueberspringt alles, was nicht mehr hierin steht
            for (int tx = x0; tx <= x1; tx++)
                for (int ty = y0; ty <= y1; ty++) {
                    if (ty < 0 || ty >= n) continue;
                    int wx = (int) (((tx % n) + n) % n);
                    Bitmap b = kachel(z, wx, ty);
                    if (b != null) c.drawBitmap(b, (float) (tx * 256 - ox), (float) (ty * 256 - oy), bild);
                }
            if (route.size() > 1) {
                linie.reset();
                for (int i = 0; i < route.size(); i++) {
                    float x = (float) (lonX(route.get(i)[1], w) - ox), y = (float) (latY(route.get(i)[0], w) - oy);
                    if (i == 0) linie.moveTo(x, y); else linie.lineTo(x, y);
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(4 * k); p.setColor(Punkt.FG);
                c.drawPath(linie, p);
            }
            if (ziel != null) {
                float x = (float) (lonX(ziel[1], w) - ox), y = (float) (latY(ziel[0], w) - oy);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * k); p.setColor(Punkt.FG);
                c.drawCircle(x, y, 9 * k, p);
            }
            p.setStyle(Paint.Style.FILL);
            if (ich != null) {
                float x = (float) (lonX(ich.getLongitude(), w) - ox), y = (float) (latY(ich.getLatitude(), w) - oy);
                double mProPx = 156543.03 * Math.cos(Math.toRadians(ich.getLatitude())) / n;
                float r = (float) Math.min(W, ich.getAccuracy() / mProPx);
                p.setColor(Punkt.FAINT); c.drawCircle(x, y, r, p);
                p.setColor(Punkt.BG); c.drawCircle(x, y, 8 * k, p);
                p.setColor(Punkt.FG); c.drawCircle(x, y, 6 * k, p);
            }
            String oben = ziel != null && zielName != null ? zielName : "";
            String unten = meldung;
            if (!schritte.isEmpty() && ich != null && schritt < schritte.size()) {
                Schritt s = schritte.get(schritt);
                unten = (s.text.equals("Ziel erreicht") ? "Ziel in " : "In ") + meter(abstand(ich.getLatitude(), ich.getLongitude(), s.lat, s.lon)) + ": " + s.text;
            }
            if (!oben.isEmpty()) band(c, oben, 0, 30 * k, 17, Punkt.DIM, W);
            if (unten != null && !unten.isEmpty()) band(c, unten, H - 36 * k, H, 20, Punkt.FG, W);
            else {
                p.setTextSize(10 * k); p.setColor(Punkt.DIM);
                String q = "Esri, HERE, Garmin, © OpenStreetMap";
                c.drawText(q, W - p.measureText(q) - 4, H - 4, p);
            }
        }

        void band(Canvas c, String s, float top, float bottom, int size, int farbe, int W) {
            p.setColor(0xe6000000 | (Punkt.BG & 0xffffff)); c.drawRect(0, top, W, bottom, p);
            p.setTextSize(size * k); p.setColor(farbe);
            c.drawText(Punkt.fit(p, s, W - 2 * Punkt.FOCUS_X - 4), Punkt.FOCUS_X + 2, bottom - (bottom - top - size * k * 0.72f) / 2, p);
        }
    }
}
