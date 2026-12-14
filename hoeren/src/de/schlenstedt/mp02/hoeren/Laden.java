package de.schlenstedt.mp02.hoeren;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Laedt neue Folgen nur im WLAN und waehrend das Telefon am Strom haengt; unterwegs kostet das weder
 * Datenvolumen noch Akku. Raeumt dabei gehoerte Folgen weg.
 */
public class Laden extends JobService {
    static final int ID = 7;
    static final int NEWEST = 2; // je Sendung die neuesten zwei bereithalten

    static void plan(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        // immer neu einplanen (gleiche ID ersetzt), damit geaenderte Bedingungen auch fuer alte Installationen gelten
        js.schedule(new JobInfo.Builder(ID, new ComponentName(c, Laden.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true) // nur wenn das Telefon ruht (nachts am Ladegeraet), nie gleich nach dem Start
            .setPeriodic(6 * 3600 * 1000L)
            .setPersisted(true)
            .build());
    }

    private volatile Thread worker;

    @Override public boolean onStartJob(final JobParameters p) {
        // Lastspitzen vermeiden: in den ersten 15 Minuten nach dem Start nichts tun (dann uebersetzt Android noch Apps)
        if (android.os.SystemClock.elapsedRealtime() < 15 * 60000L) return false;
        worker = new Thread(() -> {
            try { run(this); } catch (Exception ignored) { }
            jobFinished(p, false);
        });
        worker.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        // Strom oder WLAN weg: abbrechen, halbe Dateien bleiben als .part liegen und werden beim naechsten Mal ersetzt
        if (worker != null) worker.interrupt();
        return true;
    }

    static void run(Context c) {
        Lib.refresh(c);
        SharedPreferences pos = c.getSharedPreferences("pos", MODE_PRIVATE);
        List<Lib.Feed> feeds = Lib.load(c);
        if (feeds.isEmpty()) return; // keine Sendungen bekannt (feeds.txt fehlt?): nichts loeschen
        Set<String> keep = new HashSet<>();
        for (Lib.Feed f : feeds) {
            int n = 0;
            for (Lib.Ep e : f.eps) {
                boolean done = pos.getBoolean("done_" + e.key(), false) && !pos.contains(e.key());
                File file = Lib.local(e);
                if (done) continue;
                if (n < NEWEST || pos.contains(e.key()) || pos.getBoolean("manuell_" + e.key(), false)) { // neueste, angefangene, von Hand geladene
                    keep.add(file.getAbsolutePath());
                    if (!file.exists() && !Thread.currentThread().isInterrupted()) {
                        try { Lib.download(e); } catch (Exception ignored) { }
                    }
                }
                n++;
            }
        }
        // Sonst nur selbst angelegte Folgen-Dateien (<hex>.<endung>[.part]) entfernen: gehoert, zu alt oder abgebrochen.
        // Fremde Dateien, die jemand in die Ordner gelegt hat, bleiben unberuehrt.
        File[] dirs = Lib.PODS.listFiles();
        if (dirs == null) return;
        for (File d : dirs) {
            if (!d.isDirectory()) continue;
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                if (keep.contains(f.getAbsolutePath()) || !f.isFile() || !f.getName().matches("[0-9a-f]{1,8}\\.[a-z0-9]{2,5}(\\.part)?")) continue;
                if (f.getName().endsWith(".part") && System.currentTimeMillis() - f.lastModified() < 10 * 60000L) continue; // laeuft vielleicht gerade
                f.delete();
            }
            String[] left = d.list();
            if (left != null && left.length == 0) d.delete();
        }
    }
}
