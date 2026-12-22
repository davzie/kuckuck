package de.schlenstedt.mp02.tickets;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.HashSet;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.SSLSocketFactory;

/** Das Postfach fuer Bahntickets: Zugang (Passwort mit einem Schluessel aus dem Android-Schluesselspeicher verschluesselt), Abruf, Zeitplan. */
final class Postfach {
    private Postfach() { }
    static final int NETZ = -1, ABGELEHNT = -2;
    private static final int JOB = 1, JOB_SOFORT = 2;
    private static final String SCHLUESSEL = "postfach";

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("postfach", Context.MODE_PRIVATE); }
    static String adresse(Context c) { return sp(c).getString("user", ""); }
    static boolean da(Context c) { return !adresse(c).isEmpty(); }

    /** false: Schluesselspeicher nicht benutzbar oder Angaben unvollstaendig; dann wird nichts gespeichert. */
    static boolean setzen(Context c, String user, String pass, String host) {
        user = user.trim(); host = host.trim();
        pass = pass.trim();
        if (user.indexOf('@') < 1 || user.endsWith("@") || pass.isEmpty()) return false;
        // Google zeigt App-Passwoerter in Vierergruppen; die Leerzeichen gehoeren nicht dazu
        if (Mail.server(user).equals("imap.gmail.com") && pass.replace(" ", "").matches("[a-z]{16}")) pass = pass.replace(" ", "");
        try {
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.ENCRYPT_MODE, schluessel());
            String geheim = Base64.encodeToString(x.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(x.doFinal(pass.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
            sp(c).edit().putString("user", user).putString("host", host).putString("geheim", geheim).remove("abruf").commit();
        } catch (Exception e) { return false; }
        planen(c);
        return true;
    }

    /** Zugang vergessen. Uebernommene Tickets bleiben. */
    static void weg(Context c) {
        sp(c).edit().clear().commit();
        ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancelAll();
        try { KeyStore k = KeyStore.getInstance("AndroidKeyStore"); k.load(null); k.deleteEntry(SCHLUESSEL); } catch (Exception ignored) { }
    }

    private static SecretKey schluessel() throws Exception {
        KeyStore k = KeyStore.getInstance("AndroidKeyStore");
        k.load(null);
        SecretKey s = (SecretKey) k.getKey(SCHLUESSEL, null);
        if (s != null) return s;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(SCHLUESSEL, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    private static String passwort(Context c) throws Exception {
        String[] t = sp(c).getString("geheim", "").split(":");
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.DECRYPT_MODE, schluessel(), new GCMParameterSpec(128, Base64.decode(t[0], Base64.NO_WRAP)));
        return new String(x.doFinal(Base64.decode(t[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }

    /** Postfach durchsehen. Ergebnis: Zahl der neuen Tickets, NETZ oder ABGELEHNT. Nie im Hauptfaden rufen. */
    static synchronized int abrufen(Context c) {
        SharedPreferences sp = sp(c);
        String user = adresse(c), host = sp.getString("host", "");
        if (user.isEmpty()) return 0;
        String pass;
        try { pass = passwort(c); } catch (Exception e) { return ABGELEHNT; } // Schluessel weg (z. B. zurueckgesetzt): neu eingeben
        final int[] neu = {0};
        Set<String> gelesen = new HashSet<>(sp.getStringSet("gelesen", new HashSet<String>()));
        File tmp = new File(c.getCacheDir(), "mail.pdf");
        int erg;
        try (Mail m = new Mail(host.isEmpty() ? Mail.server(user) : host, 993, (SSLSocketFactory) SSLSocketFactory.getDefault())) {
            m.lesen(user, pass, gelesen, a -> {
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(a.pdf); }
                neu[0] += Math.max(0, PdfImport.lesen(c, tmp, PdfImport.titel(a.name), true));
            });
            erg = neu[0];
        } catch (Mail.Abgelehnt e) { erg = ABGELEHNT; }
        catch (Exception | OutOfMemoryError e) { erg = neu[0] > 0 ? neu[0] : NETZ; }
        tmp.delete();
        if (!user.equals(adresse(c))) return neu[0]; // Zugang inzwischen entfernt oder gewechselt
        SharedPreferences.Editor e = sp.edit().putStringSet("gelesen", gelesen);
        if (erg != NETZ) e.putLong("abruf", System.currentTimeMillis());
        e.commit();
        return erg;
    }

    static void planen(Context c) {
        ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(new JobInfo.Builder(JOB, new ComponentName(c, Abruf.class))
            .setPeriodic(6 * 3600000L).setPersisted(true).setRequiresBatteryNotLow(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    /** Viermal am Tag, damit das Ticket schon da ist, wenn im Zug das Netz fehlt. */
    public static class Abruf extends JobService {
        @Override public boolean onStartJob(final JobParameters p) {
            if (p.getJobId() == JOB && android.os.SystemClock.elapsedRealtime() < 15 * 60000L) return false; // nicht in die Lastspitze nach dem Start
            new Thread(() -> { abrufen(this); jobFinished(p, false); }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return false; }
    }

    /**
     * Zugang vom Rechner (Assistent, installer.sh):  am broadcast -n de.schlenstedt.mp02.tickets/.Postfach$Zugang
     * --es user ADRESSE --es pass APP-PASSWORT [--es host IMAP-SERVER]. Geschuetzt mit DUMP: das hat nur die adb-Shell.
     */
    public static class Zugang extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String u = i.getStringExtra("user"), p = i.getStringExtra("pass"), h = i.getStringExtra("host");
            if (!setzen(c, u == null ? "" : u, p == null ? "" : p, h == null ? "" : h)) { setResultCode(2); return; }
            setResultCode(1);
            ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(new JobInfo.Builder(JOB_SOFORT, new ComponentName(c, Abruf.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        }
    }
}
