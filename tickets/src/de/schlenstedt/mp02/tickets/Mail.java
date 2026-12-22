package de.schlenstedt.mp02.tickets;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Sucht im Postfach Mails der Bahn und gibt ihre PDF-Anhaenge heraus. Kleiner IMAP-Leser, immer verschluesselt und nur lesend:
 * EXAMINE und BODY.PEEK aendern nichts und lassen Mails ungelesen. Gesucht wird auf dem Server; geladen werden nur die Treffer.
 * Nach FOX Gleis Light (MIT, siehe res/raw/lizenz_fox_gleis_light.txt). Ohne Android-Klassen (testbar).
 */
final class Mail implements Closeable {
    /** Der Server hat Adresse oder Passwort abgelehnt. */
    static final class Abgelehnt extends IOException { private static final long serialVersionUID = 1; Abgelehnt() { super("login"); } }

    static final class Anhang { final String name; final byte[] pdf; Anhang(String n, byte[] p) { name = n; pdf = p; } }

    interface Abnehmer { void nimm(Anhang a) throws IOException; }

    private static final int MAX_MAIL = 8_000_000, MAX_JE_LAUF = 40;

    private final Socket s;
    private final InputStream in;
    private int nr;
    private String ordner = "INBOX", stand = "0";

    Mail(String host, int port, SSLSocketFactory tls) throws IOException {
        Socket roh = new Socket();
        SSLSocket x = null;
        try {
            roh.connect(new InetSocketAddress(host, port), 15000);
            roh.setSoTimeout(30000);
            x = (SSLSocket) tls.createSocket(roh, host, port, true);
            SSLParameters p = x.getSSLParameters();
            p.setEndpointIdentificationAlgorithm("HTTPS"); // sonst wird der Servername im Zertifikat nicht geprueft
            x.setSSLParameters(p);
            x.startHandshake();
            in = new BufferedInputStream(x.getInputStream(), 16384);
            s = x;
            if (!zeile().startsWith("* OK")) throw new IOException("kein IMAP");
        } catch (IOException | RuntimeException e) { try { (x != null ? x : roh).close(); } catch (IOException ignored) { } throw e; }
    }

    /**
     * Alle noch nicht gelesenen Bahn-Mails des letzten Jahres, neueste zuerst. Jede vollstaendig verarbeitete Mail kommt in
     * gelesen; bricht die Verbindung ab, geht es beim naechsten Mal dort weiter.
     */
    void lesen(String user, String pass, Set<String> gelesen, Abnehmer ab) throws IOException {
        try { befehl("LOGIN " + q(user) + " " + q(pass)); } catch (Nein e) { throw new Abgelehnt(); }
        // Archivierte Mails liegen nicht im Posteingang: gibt es einen Ordner „Alle Nachrichten“ (Gmail), dort suchen
        try {
            for (Antwort a : befehl("LIST \"\" \"*\"")) {
                Matcher m = Pattern.compile("(?i)^\\* LIST \\([^)]*\\\\All\\b[^)]*\\) (?:\"[^\"]*\"|NIL) (\"(?:[^\"\\\\]|\\\\.)*\"|\\S+)$").matcher(a.text);
                if (m.find()) ordner = m.group(1);
            }
        } catch (Nein ignored) { }
        for (Antwort a : befehl("EXAMINE " + ordner)) {
            Matcher m = Pattern.compile("(?i)UIDVALIDITY (\\d+)").matcher(a.text);
            if (m.find()) stand = m.group(1);
        }
        String seit = LocalDate.now().minusDays(365).format(DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.US));
        // Absender Bahn, oder von einem selbst weitergeleitet und die Bahn steht im Text
        String wer = "OR FROM \"bahn.de\" OR FROM \"bahn.com\" OR FROM \"@db.de\" (FROM " + q(user) + " TEXT \"bahn.de\")";
        List<Long> uids = new ArrayList<>();
        for (Antwort a : befehl("UID SEARCH SINCE " + seit + " SMALLER " + MAX_MAIL + " " + wer)) {
            if (!a.text.toUpperCase(Locale.ROOT).startsWith("* SEARCH")) continue;
            for (String t : a.text.substring(8).trim().split("\\s+")) if (t.matches("\\d{1,18}")) uids.add(Long.parseLong(t));
        }
        Collections.sort(uids, Collections.reverseOrder());
        int n = 0;
        for (long uid : uids) {
            String merk = user + "|" + ordner + "|" + stand + "|" + uid;
            if (gelesen.contains(merk)) continue;
            if (++n > MAX_JE_LAUF) break;
            byte[] mail = null;
            for (Antwort a : befehl("UID FETCH " + uid + " BODY.PEEK[]")) for (byte[] b : a.bloecke) if (mail == null || b.length > mail.length) mail = b;
            if (mail != null) for (Anhang a : anhaenge(mail)) ab.nimm(a);
            gelesen.add(merk);
        }
        try { befehl("LOGOUT"); } catch (IOException ignored) { }
    }

    @Override public void close() { try { s.setSoTimeout(1000); s.close(); } catch (IOException ignored) { } }

    // ---------- IMAP ----------
    private static final class Nein extends IOException { private static final long serialVersionUID = 1; Nein(String s) { super(s); } }
    private static final class Antwort { String text; final List<byte[]> bloecke = new ArrayList<>(); }

    private static String q(String v) throws IOException {
        for (int i = 0; i < v.length(); i++) if (v.charAt(i) < 32) throw new IOException("Steuerzeichen");
        return "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private List<Antwort> befehl(String b) throws IOException {
        String marke = "A" + ++nr + " ";
        s.getOutputStream().write((marke + b + "\r\n").getBytes(StandardCharsets.UTF_8));
        s.getOutputStream().flush();
        List<Antwort> l = new ArrayList<>();
        while (true) {
            Antwort a = new Antwort();
            StringBuilder t = new StringBuilder();
            while (true) { // „{n}“ am Zeilenende: es folgen n Bytes, dann geht die Zeile weiter
                String z = zeile();
                Matcher m = Pattern.compile("\\{(\\d{1,9})\\}$").matcher(z);
                if (!m.find()) { t.append(z); break; }
                int n = Integer.parseInt(m.group(1));
                if (n > MAX_MAIL + 1_000_000) throw new IOException("zu gross");
                byte[] d = new byte[n];
                for (int i = 0, k; i < n; i += k) if ((k = in.read(d, i, n - i)) < 0) throw new IOException("abgebrochen");
                a.bloecke.add(d);
                t.append(z, 0, m.start());
            }
            a.text = t.toString();
            if (!a.text.startsWith(marke)) { l.add(a); continue; }
            if (a.text.regionMatches(true, marke.length(), "OK", 0, 2)) return l;
            throw new Nein(a.text);
        }
    }

    private String zeile() throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new IOException("abgebrochen");
            if (o.size() > 1_000_000) throw new IOException("Zeile zu lang");
            if (c != '\r') o.write(c);
        }
        return new String(o.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    // ---------- MIME: nur die PDF-Anhaenge ----------
    static List<Anhang> anhaenge(byte[] mail) {
        List<Anhang> l = new ArrayList<>();
        teil(new String(mail, StandardCharsets.ISO_8859_1), 0, l);
        return l;
    }

    private static void teil(String t, int tiefe, List<Anhang> l) {
        if (tiefe > 8) return;
        Matcher ende = Pattern.compile("\r?\n\r?\n").matcher(t);
        if (!ende.find()) return;
        Map<String, String> kopf = new HashMap<>();
        for (String z : t.substring(0, ende.start()).replaceAll("\r?\n[ \t]+", " ").split("\r?\n")) {
            int d = z.indexOf(':');
            if (d > 0) kopf.putIfAbsent(z.substring(0, d).trim().toLowerCase(Locale.ROOT), z.substring(d + 1).trim());
        }
        String art = kopf.getOrDefault("content-type", ""), typ = art.toLowerCase(Locale.ROOT);
        String inhalt = t.substring(ende.end());
        if (typ.startsWith("multipart/")) {
            String g = wert(art, "boundary");
            if (g == null || g.isEmpty()) return;
            // fuehrender Umbruch, damit auch ein Teil ohne Kopfzeilen richtig zerfaellt
            String[] ts = ("\n" + inhalt).split("\r?\n--" + Pattern.quote(g));
            for (int i = 1; i < ts.length && !ts[i].startsWith("--"); i++) teil(ts[i].replaceFirst("^[ \t]*\r?\n", ""), tiefe + 1, l);
            return;
        }
        String form = kopf.getOrDefault("content-transfer-encoding", "").toLowerCase(Locale.ROOT);
        if (typ.startsWith("message/rfc822")) { teil(inhalt, tiefe + 1, l); return; }
        if (typ.isEmpty() || typ.startsWith("text/") || typ.startsWith("image/")) return;
        byte[] b;
        try { b = form.contains("base64") ? Base64.getMimeDecoder().decode(inhalt.getBytes(StandardCharsets.ISO_8859_1)) : form.contains("quoted") ? qp(inhalt) : inhalt.getBytes(StandardCharsets.ISO_8859_1); }
        catch (IllegalArgumentException e) { return; }
        if (b.length < 100 || b[0] != '%' || b[1] != 'P' || b[2] != 'D' || b[3] != 'F') return;
        String name = wert(kopf.getOrDefault("content-disposition", ""), "filename");
        if (name == null) name = wert(art, "name");
        l.add(new Anhang(name == null ? "" : wort(name), b));
    }

    private static String wert(String kopf, String feld) {
        Matcher m = Pattern.compile("(?i)[;\\s]" + feld + "\\*=([^'\\s;]*)'[^']*'([^;\\s]+)").matcher(kopf);
        if (m.find()) return zeichen(qp(m.group(2).replace("=", "=3D").replace('%', '=')), m.group(1)); // RFC 2231
        m = Pattern.compile("(?i)[;\\s]" + feld + "=(?:\"([^\"]*)\"|([^;\\s]+))").matcher(kopf);
        return !m.find() ? null : m.group(1) != null ? m.group(1) : m.group(2);
    }

    /** =?utf-8?B?…?= bzw. ?Q? (RFC 2047). */
    private static String wort(String v) {
        Matcher m = Pattern.compile("=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=").matcher(v.replaceAll("\\?=\\s+=\\?", "?==?"));
        StringBuffer o = new StringBuffer();
        while (m.find()) {
            byte[] b;
            try { b = m.group(2).equalsIgnoreCase("B") ? Base64.getMimeDecoder().decode(m.group(3)) : qp(m.group(3).replace('_', ' ')); } catch (IllegalArgumentException e) { b = new byte[0]; }
            m.appendReplacement(o, Matcher.quoteReplacement(zeichen(b, m.group(1))));
        }
        return m.appendTail(o).toString();
    }

    private static String zeichen(byte[] b, String satz) {
        try { return new String(b, Charset.forName(satz)); } catch (IllegalArgumentException e) { return new String(b, StandardCharsets.UTF_8); }
    }

    private static byte[] qp(String t) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c != '=') { o.write(c); continue; }
            if (t.startsWith("\r\n", i + 1)) { i += 2; continue; }
            if (t.startsWith("\n", i + 1)) { i++; continue; }
            int h = i + 2 < t.length() ? Character.digit(t.charAt(i + 1), 16) : -1, n = h < 0 ? -1 : Character.digit(t.charAt(i + 2), 16);
            if (n < 0) { o.write(c); continue; }
            o.write(h * 16 + n); i += 2;
        }
        return o.toByteArray();
    }

    /** IMAP-Server zur Adresse (Port 993). */
    static String server(String adresse) {
        String d = adresse.substring(adresse.lastIndexOf('@') + 1).trim().toLowerCase(Locale.ROOT);
        switch (d) {
            case "gmail.com": case "googlemail.com": return "imap.gmail.com";
            case "icloud.com": case "me.com": case "mac.com": return "imap.mail.me.com";
            case "gmx.de": case "gmx.net": case "gmx.at": case "gmx.ch": return "imap.gmx.net";
            case "posteo.de": case "posteo.net": return "posteo.de";
            case "t-online.de": return "secureimap.t-online.de";
            default: return "imap." + d;
        }
    }
}
