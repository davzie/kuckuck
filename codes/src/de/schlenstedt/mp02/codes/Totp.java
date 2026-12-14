package de.schlenstedt.mp02.codes;

import android.net.Uri;
import java.nio.ByteBuffer;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Zeitbasierte Einmalcodes nach RFC 6238 (wie Google Authenticator). */
final class Totp {
    String name, issuer, algo = "SHA1";
    byte[] secret;
    int digits = 6, period = 30;

    /** Liest eine otpauth://totp/…-Adresse, wie sie in jedem Zwei-Faktor-QR-Code steckt. */
    static Totp parse(String uri) {
        Uri u = Uri.parse(uri.trim());
        if (!"otpauth".equals(u.getScheme()) || !"totp".equals(u.getHost())) return null;
        Totp t = new Totp();
        String label = u.getPath() == null ? "" : u.getPath().replaceFirst("^/", "");
        t.issuer = u.getQueryParameter("issuer");
        int colon = label.indexOf(':');
        if (colon > 0) { if (t.issuer == null) t.issuer = label.substring(0, colon); label = label.substring(colon + 1); }
        t.name = label.trim();
        String s = u.getQueryParameter("secret");
        if (s == null) return null;
        t.secret = base32(s);
        if (t.secret.length == 0) return null;
        try {
            if (u.getQueryParameter("digits") != null) t.digits = Integer.parseInt(u.getQueryParameter("digits").trim());
            if (u.getQueryParameter("period") != null) t.period = Integer.parseInt(u.getQueryParameter("period").trim());
        } catch (NumberFormatException e) { return null; }
        if (u.getQueryParameter("algorithm") != null) t.algo = u.getQueryParameter("algorithm").toUpperCase(Locale.ROOT);
        // Unsinnige Werte ablehnen (period 0 teilte sonst jede Sekunde durch null, die App stuerzte bei jedem Start)
        if (t.period <= 0 || t.period > 3600 || t.digits < 6 || t.digits > 8) return null;
        if (!t.algo.equals("SHA1") && !t.algo.equals("SHA256") && !t.algo.equals("SHA512")) return null;
        return t;
    }

    static byte[] base32(String s) {
        s = s.replace("=", "").replace(" ", "").toUpperCase(Locale.ROOT);
        ByteBuffer out = ByteBuffer.allocate(s.length() * 5 / 8 + 1);
        int buf = 0, bits = 0;
        for (char ch : s.toCharArray()) {
            int v = ch >= 'A' && ch <= 'Z' ? ch - 'A' : ch >= '2' && ch <= '7' ? ch - '2' + 26 : -1;
            if (v < 0) continue;
            buf = (buf << 5) | v;
            bits += 5;
            if (bits >= 8) { out.put((byte) (buf >> (bits - 8))); bits -= 8; }
        }
        byte[] r = new byte[out.position()];
        out.rewind();
        out.get(r);
        return r;
    }

    String code(long now) {
        try {
            long counter = now / 1000 / period;
            Mac mac = Mac.getInstance("Hmac" + algo);
            mac.init(new SecretKeySpec(secret, "Hmac" + algo));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array());
            int o = h[h.length - 1] & 0x0f;
            int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 0xff) << 16) | ((h[o + 2] & 0xff) << 8) | (h[o + 3] & 0xff);
            String c = String.valueOf(bin % (int) Math.pow(10, digits));
            while (c.length() < digits) c = "0" + c;
            // In Dreiergruppen wie auf dem iPhone: 123 456
            return digits == 6 ? c.substring(0, 3) + " " + c.substring(3) : c;
        } catch (Exception e) {
            return null; // die App zeigt dann „Fehler“
        }
    }

    int left(long now) { return period - (int) ((now / 1000) % period); }

    String label() { return issuer != null && !issuer.isEmpty() ? issuer : name; }
}
