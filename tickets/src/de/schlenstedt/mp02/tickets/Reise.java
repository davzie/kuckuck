package de.schlenstedt.mp02.tickets;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strecke, Reisetag und Abfahrt aus dem Text einer Bahn-Fahrkarte. Was nicht sicher erkannt wird, bleibt leer.
 * Uebertragen aus FOX Gleis Light (MIT, siehe res/raw/lizenz_fox_gleis_light.txt). Ohne Android-Klassen (testbar).
 */
final class Reise {
    String von = "", nach = "", zeit = "";
    LocalDate tag;
    /** Letzter Tag, der im PDF nach Fahrt aussieht (Rueckfahrt, „gültig bis“): erst danach gilt das Ticket als gefahren. */
    LocalDate bis;

    private static final List<String> MONATE = Arrays.asList("jan", "feb", "mär", "apr", "mai", "jun", "jul", "aug", "sep", "okt", "nov", "dez");
    private static final Pattern DATUM = Pattern.compile("(\\d{1,2})\\.\\s?(?:(\\d{1,2})\\.|([A-Za-zÄÖÜäöü]{3,9})\\.?)\\s?(20\\d{2})");
    /** Tage, die nichts mit der Fahrt zu tun haben (Kauf, Rechnung …). */
    private static final Pattern KEIN_REISETAG = Pattern.compile("(?i)(buchung|gebucht|bestell|rechnung|auftragsdatum|kauf|erstellt|ausgestellt|ausgabe|druck|zahlung|storn|erstattung|geburt|stand)[^\\n]{0,30}$");
    private static final Pattern REISETAG = Pattern.compile("(?i)(hinfahrt|fahrtantritt|reisedatum|reisetag|fahrtag|gültig(?:keit)?|gilt|fahrt am|abfahrt)");
    /** Fahrplanzeile „Freiburg(Breisgau) Hbf Fr. 23.10. ab 07:05“. */
    private static final Pattern HALT = Pattern.compile("(?m)^(.{2,60}?)\\s+(?:(?:Mo|Di|Mi|Do|Fr|Sa|So)\\.?,?\\s+)?(?:(\\d{1,2})\\.(\\d{1,2})\\.(?:20\\d{2})?\\s+)?(ab|an)\\s+(\\d{1,2}:\\d{2})");
    private static final Pattern VON_NACH = Pattern.compile("(?i)\\bvon:?\\s+([^\\n]{2,60}?)\\s*\\n?\\s*\\bnach:?\\s+([^\\n]{2,60})");
    private static final Pattern PFEIL = Pattern.compile("(?m)(?:^|:\\s*)([A-ZÄÖÜ][^\\n:→]{1,60}?)\\s*(?:→|->|⟶|➔|►|▶|⇒|>)\\s*([A-ZÄÖÜ][^\\n]{1,60})");
    private static final String[] KEIN_BAHNHOF = {"halt", "datum", "zeit", "gleis", "ihre", "fahrkarte", "ticket", "reservierung", "preis", "betrag",
        "auftrag", "buchung", "klasse", "erwachsen", "hinweis", "seite", "produkte", "bahncard", "summe"};

    static Reise lesen(String text, LocalDate heute) {
        Reise r = new Reise();
        int[] tagMonat = r.fahrplan(text);
        if (r.von.isEmpty() && !r.paar(VON_NACH, text)) r.paar(PFEIL, text);
        r.tag = reisetag(text);
        if (r.tag == null && tagMonat != null) {
            r.tag = datum(tagMonat[0], tagMonat[1], heute.getYear());
            if (r.tag != null && r.tag.isBefore(heute.minusDays(1))) r.tag = datum(tagMonat[0], tagMonat[1], heute.getYear() + 1);
        }
        r.bis = r.tag;
        if (r.tag != null) {
            Matcher m = DATUM.matcher(text);
            while (m.find()) if (!KEIN_REISETAG.matcher(davor(text, m.start())).find()) r.spaeter(datum(m));
            m = HALT.matcher(text); // Fahrplanzeilen nennen kein Jahr
            while (m.find()) if (m.group(2) != null) {
                int t = Integer.parseInt(m.group(2)), mo = Integer.parseInt(m.group(3));
                LocalDate d = datum(t, mo, r.tag.getYear());
                r.spaeter(d != null && d.isBefore(r.tag) ? datum(t, mo, r.tag.getYear() + 1) : d);
            }
        }
        r.von = sauber(r.von); r.nach = sauber(r.nach);
        return r;
    }

    private void spaeter(LocalDate d) { if (d != null && d.isAfter(bis) && d.isBefore(tag.plusYears(1))) bis = d; }

    private static String davor(String t, int i) {
        String v = t.substring(Math.max(0, i - 45), i);
        return v.substring(v.lastIndexOf('\n') + 1);
    }

    private static LocalDate datum(Matcher m) {
        int mo = m.group(2) != null ? Integer.parseInt(m.group(2)) : MONATE.indexOf(m.group(3).substring(0, 3).toLowerCase(Locale.GERMAN).replace("mar", "mär")) + 1;
        return datum(Integer.parseInt(m.group(1)), mo, Integer.parseInt(m.group(4)));
    }

    /** Erster Halt mit „ab“ = Start, letzter mit „an“ = Ziel; gibt {Tag, Monat} der Abfahrt zurueck. */
    private int[] fahrplan(String text) {
        Matcher m = HALT.matcher(text);
        String start = null, ziel = null, amTag = null, um = "";
        int[] tm = null;
        while (m.find()) {
            String b = m.group(1).trim();
            b = b.substring(b.lastIndexOf('\t') + 1).trim();
            if (!bahnhof(b)) continue;
            if ("an".equals(m.group(4))) { if (start != null) {
                ziel = b;
                if (tm != null && m.group(2) != null && tm[0] == Integer.parseInt(m.group(2)) && tm[1] == Integer.parseInt(m.group(3))) amTag = b;
            } }
            else if (start == null) { start = b; um = m.group(5); if (m.group(2) != null) tm = new int[]{Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))}; }
        }
        if (start == null || ziel == null) return null;
        zeit = um;
        if (start.equalsIgnoreCase(ziel)) ziel = amTag; // Hin und zurueck: Ziel ist die letzte Ankunft am Reisetag
        if (ziel == null || start.equalsIgnoreCase(ziel)) return tm; // am selben Tag zurueck: Strecke aus „Von … nach …“
        von = start; nach = ziel;
        return tm;
    }

    private boolean paar(Pattern p, String text) {
        Matcher m = p.matcher(text);
        if (!m.find()) return false;
        String a = m.group(1).trim();
        String b = m.group(2).split("(?i),|\\t|\\s+(?:mit|über|via|am|ab|an|gleis|klasse|hinfahrt|rückfahrt|\\d{1,2}\\.\\d{1,2}\\.)(?:\\b|(?<=\\.))|\\s{2,}")[0].trim();
        if (!bahnhof(a) || !bahnhof(b)) return false;
        von = a; nach = b;
        return true;
    }

    private static LocalDate reisetag(String t) {
        List<LocalDate> moeglich = new ArrayList<>();
        Matcher m = DATUM.matcher(t);
        while (m.find()) {
            LocalDate d = datum(m);
            String vor = davor(t, m.start());
            if (d == null || KEIN_REISETAG.matcher(vor).find()) continue;
            if (REISETAG.matcher(vor).find()) return d;
            moeglich.add(d);
        }
        return moeglich.isEmpty() ? null : moeglich.get(0);
    }

    private static LocalDate datum(int t, int m, int j) { try { return LocalDate.of(j, m, t); } catch (java.time.DateTimeException e) { return null; } }

    private static boolean bahnhof(String s) {
        if (s.length() < 2 || s.length() > 50) return false;
        int bu = 0, zi = 0;
        for (char c : s.toCharArray()) { if (Character.isLetter(c)) bu++; else if (Character.isDigit(c)) zi++; }
        if (bu < 2 || zi > 3) return false;
        String k = s.toLowerCase(Locale.GERMAN);
        for (String x : KEIN_BAHNHOF) if (k.equals(x) || k.startsWith(x + " ") || k.startsWith(x + ":")) return false;
        return true;
    }

    /** „Freiburg(Breisgau) Hbf“ → „Freiburg (Breisgau)“: auf 320 Punkten zaehlt der Ort, nicht das „Hbf“. */
    private static String sauber(String s) {
        return s.replaceAll("(\\S)\\(", "$1 (").replaceAll("\\)(\\p{L})", ") $1").replaceAll("\\s+", " ").replaceAll("[,.:;-]+$", "").replaceAll(" Hbf$", "").trim();
    }
}
