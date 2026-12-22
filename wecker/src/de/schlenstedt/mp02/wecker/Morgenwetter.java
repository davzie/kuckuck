package de.schlenstedt.mp02.wecker;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Das Wetter fuer „Guten Morgen“. Schon waehrend der Wecker klingelt wird die Wetter-App im Hintergrund um frische Werte gebeten
 * (holen); bis sie da sind oder wenn es kein Netz gibt, gilt die Datei wetter.txt, solange sie den heutigen Tag noch enthaelt.
 */
final class Morgenwetter {
    private static final Uri QUELLE = Uri.parse("content://de.schlenstedt.mp02.wetter.morgen");
    private static final int VERSUCHE = 12; // alle 10 s: nach der Schlafenszeit braucht der Funk einen Moment
    private static boolean laeuft;
    private static String text;
    static Runnable horcher; // „Guten Morgen“, solange es offen ist

    /** Lage heute und in der Nacht; jetztCode -1 und jetzt null, wenn die Werte aelter als zwei Stunden sind. */
    String heute, nacht, nachtMin, min, max, jetzt;
    int regen, code = -1, jetztCode = -1;
    boolean hell = true;

    static synchronized void holen(Context c) {
        if (laeuft) return;
        laeuft = true;
        final Context a = c.getApplicationContext();
        new Thread(() -> {
            try {
                for (int i = 0; i < VERSUCHE; i++) {
                    Bundle b = a.getContentResolver().call(QUELLE, "laden", null, null);
                    final String t = b == null ? null : b.getString("text");
                    if (t != null) {
                        new Handler(Looper.getMainLooper()).post(() -> { text = t; if (horcher != null) horcher.run(); });
                        break;
                    }
                    Thread.sleep(10000);
                }
            } catch (Exception ignored) { } // keine Wetter-App: es bleibt bei der Datei
            synchronized (Morgenwetter.class) { laeuft = false; }
        }).start();
    }

    /** Aus den frischen Werten, sonst aus der Datei; null, wenn fuer heute nichts bekannt ist. */
    static Morgenwetter lesen() {
        Morgenwetter w = text == null ? null : aus(java.util.Arrays.asList(text.split("\n")));
        return w != null ? w : aus(GutenMorgen.zeilen(GutenMorgen.datei("wetter.txt")));
    }

    private static Morgenwetter aus(List<String> zeilen) {
        Map<String, String> m = new HashMap<>();
        for (String z : zeilen) { int p = z.indexOf('='); if (p > 0) m.put(z.substring(0, p), z.substring(p + 1).trim()); }
        String tag = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        String v = m.get("tag." + tag);
        if (v == null) return null;
        String[] t = v.split("\\|");
        if (t.length < 4) return null;
        Morgenwetter w = new Morgenwetter();
        w.heute = t[0]; w.min = t[1].trim(); w.max = t[2].trim(); w.regen = zahl(t[3], 0);
        if (t.length > 4) w.code = zahl(t[4], -1);
        String n = m.get("nacht");
        if (n != null) { String[] x = n.split("\\|"); if (x.length == 3 && x[0].equals(tag)) { w.nacht = x[1]; w.nachtMin = x[2]; } }
        long alter = System.currentTimeMillis() - lang(m.get("zeit"));
        String j = m.get("jetzt");
        if (j != null && alter >= 0 && alter < 2 * 3600000L) {
            w.jetzt = j.split(",")[0].trim();
            w.jetztCode = zahl(m.get("jetzt.code"), -1);
            w.hell = !"0".equals(m.get("jetzt.hell"));
        }
        return w;
    }

    private static int zahl(String s, int sonst) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return sonst; } }
    private static long lang(String s) { try { return Long.parseLong(s.trim()); } catch (Exception e) { return 0; } }
}
