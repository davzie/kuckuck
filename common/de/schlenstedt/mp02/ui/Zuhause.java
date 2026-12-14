package de.schlenstedt.mp02.ui;

import android.os.Environment;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Die Heimatadresse, einmal fuer alle eigenen Apps: /sdcard/MP02/zuhause.txt, eine Zeile „Name TAB Breite TAB Laenge“.
 * Gespeichert in der Karte (0 auf einem Suchtreffer); die Karte fuehrt mit 0 nach Hause (zu Fuss oder mit Bus und Bahn).
 * Braucht die Speicher-Berechtigung; ohne sie gibt lesen() null und speichern() false zurueck.
 */
public final class Zuhause {
    public final String name;
    public final double lat, lon;

    private Zuhause(String name, double lat, double lon) { this.name = name; this.lat = lat; this.lon = lon; }

    private static File datei() { return new File(new File(Environment.getExternalStorageDirectory(), "MP02"), "zuhause.txt"); }

    /** Gespeicherte Adresse oder null; ohne Namen heisst sie „Zuhause“ (common_home der App). */
    public static Zuhause lesen(android.content.Context c) {
        try {
            File f = datei();
            if (!f.canRead() || f.length() > 500) return null;
            byte[] b = new byte[(int) f.length()];
            int n;
            try (InputStream in = new FileInputStream(f)) { n = in.read(b); }
            if (n <= 0) return null;
            String[] t = new String(b, 0, n, StandardCharsets.UTF_8).trim().split("\t");
            if (t.length < 3) return null;
            double la = Double.parseDouble(t[1]), lo = Double.parseDouble(t[2]);
            if (la < -90 || la > 90 || lo < -180 || lo > 180) return null;
            return new Zuhause(t[0].isEmpty() ? Punkt.text(c, "common_home", "Home") : t[0], la, lo);
        } catch (Exception e) { return null; }
    }

    public static boolean speichern(String name, double lat, double lon) {
        try {
            File f = datei(), dir = f.getParentFile();
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            File tmp = new File(dir, "zuhause.tmp");
            String s = (name == null ? "" : name.replace('\t', ' ').replace('\n', ' ')) + "\t"
                + String.format(Locale.ROOT, "%.6f\t%.6f\n", lat, lon);
            try (OutputStream o = new FileOutputStream(tmp)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
            if (!tmp.renameTo(f)) { tmp.delete(); return false; }
            return true;
        } catch (Exception e) { return false; }
    }
}
