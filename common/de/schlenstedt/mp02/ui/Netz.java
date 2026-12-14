package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * Verbindung zu einer selbst betriebenen Schnittstelle (server/api.php) fuer Listen und Frage.
 *
 * Die Adresse steht NICHT im Code: Sie kommt aus der Datei /sdcard/MP02/server.txt (eine Zeile, z. B.
 * https://example.org/mp02/api.php). Fehlt die Datei oder ist sie leer, bleiben diese Funktionen aus und
 * call() meldet "Kein Server eingerichtet" (common_no_server) – die App spricht dann mit keinem Server.
 *
 * Der Zugangsschluessel kommt einmalig als Datei Download/mp02_token_<app>.txt aufs Telefon,
 * wird beim Start der App uebernommen und die Datei danach geloescht.
 */
public final class Netz {
    /** Datei mit der Server-Adresse; leer oder fehlend = Netzfunktionen aus. */
    public static final String SERVER_DATEI = "MP02/server.txt";
    private Netz() { }

    /** Server-Adresse aus /sdcard/MP02/server.txt; "" wenn nicht eingerichtet. Nur https:// und http:// gelten. */
    public static String server() {
        File f = new File(Environment.getExternalStorageDirectory(), SERVER_DATEI);
        if (!f.isFile()) return "";
        try (FileInputStream in = new FileInputStream(f)) {
            String s = new String(read(in), "UTF-8").trim();
            int nl = s.indexOf('\n');
            if (nl >= 0) s = s.substring(0, nl).trim();
            return s.startsWith("https://") || s.startsWith("http://") ? s : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** true, wenn eine Server-Adresse eingerichtet ist. */
    public static boolean aktiv() { return !server().isEmpty(); }

    public static String token(Context c) {
        SharedPreferences p = c.getSharedPreferences("netz", Context.MODE_PRIVATE);
        // Je App eine eigene Datei (mp02_token_listen.txt, mp02_token_frage.txt): die erste App loeschte sonst
        // die gemeinsame Datei, bevor die zweite sie lesen konnte. Die alte gemeinsame Datei gilt weiter als Rueckfall.
        String app = c.getPackageName().substring(c.getPackageName().lastIndexOf('.') + 1);
        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File f = new File(dl, "mp02_token_" + app + ".txt");
        if (!f.exists() && p.getString("token", "").isEmpty()) f = new File(dl, "mp02_token.txt");
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                String t = new String(read(in), "UTF-8").trim();
                if (!t.isEmpty()) p.edit().putString("token", t).commit();
            } catch (Exception ignored) { }
            f.delete();
        }
        return p.getString("token", "");
    }

    static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        return out.toByteArray();
    }

    /** GET (form == null) oder POST mit Formularfeldern {name, wert, name, wert, …}. */
    public static String call(Context c, String query, String... form) throws Exception {
        String api = server();
        if (api.isEmpty()) throw new Exception(Punkt.text(c, "common_no_server", "No server set up (MP02/server.txt)"));
        HttpURLConnection h = (HttpURLConnection) new URL(api + (query == null ? "" : "?" + query)).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(form.length > 0 ? 60000 : 15000);
        h.setRequestProperty("X-Token", token(c));
        if (form.length > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i + 1 < form.length; i += 2) {
                if (sb.length() > 0) sb.append('&');
                sb.append(URLEncoder.encode(form[i], "UTF-8")).append('=').append(URLEncoder.encode(form[i + 1], "UTF-8"));
            }
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            try (OutputStream o = h.getOutputStream()) { o.write(sb.toString().getBytes("UTF-8")); }
        }
        try {
            int code = h.getResponseCode();
            if (code == 403) throw new Exception(Punkt.text(c, "common_no_access", "No access"));
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream in = h.getInputStream()) { return new String(read(in), "UTF-8"); }
        } finally { h.disconnect(); }
    }
}
