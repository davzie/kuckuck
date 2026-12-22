package de.schlenstedt.mp02.tickets;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.zxing.BarcodeFormat;
import java.io.File;
import java.io.FileInputStream;

/** Tickets aus einem PDF uebernehmen, ob aus Download oder vom Server. */
final class PdfImport {
    private PdfImport() { }

    static File dir(Context c) { File d = new File(c.getFilesDir(), "passes"); d.mkdirs(); return d; }

    /** Dateiname ohne Endung als Titel, falls im PDF keine Strecke steht. */
    static String titel(String datei) {
        String t = datei.replaceAll("\\.[A-Za-z]+$", "").replace('_', ' ').trim();
        return t.isEmpty() ? "Ticket" : t;
    }

    /** Codes aus einem PDF ablegen. Ergebnis: Zahl der neuen Tickets, 0 = kein Code gefunden, -1 = alle schon vorhanden.
     *  mail: vom Rechner in den Mails gefunden; laengst gefahrene Reisen werden dann gar nicht erst abgelegt. */
    static synchronized int lesen(Context c, File f, String titel, boolean mail) {
        if (f.length() > 20_000_000) return 0;
        java.util.Set<String> da = new java.util.HashSet<>();
        File[] olds = dir(c).listFiles();
        if (olds != null) for (File old : olds) { Pass o = Pass.read(old); if (o != null) da.add(o.message); }
        int neu = 0, alt = 0;
        Reise reise = null;
        try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
             android.graphics.pdf.PdfRenderer pdf = new android.graphics.pdf.PdfRenderer(fd)) {
            for (int i = 0; i < Math.min(4, pdf.getPageCount()); i++) {
                com.google.zxing.Result r = seite(pdf, i);
                if (r == null) continue;
                if (!da.add(r.getText())) { alt++; continue; }
                if (reise == null) try (FileInputStream in = new FileInputStream(f)) { reise = Reise.lesen(PdfText.lesen(Pass.readAll(in), 4), java.time.LocalDate.now()); }
                if (mail && Uic.bahnCard(r.getText()) == null && reise.bis != null && reise.bis.plusDays(14).isBefore(java.time.LocalDate.now())) continue;
                String fmt = r.getBarcodeFormat() == BarcodeFormat.AZTEC ? "PKBarcodeFormatAztec" : "PKBarcodeFormatQR";
                if (Pass.ausPdf(new File(dir(c), System.currentTimeMillis() + "_p" + i + ".pkpass"), titel, fmt, r.getText(), reise)) neu++;
            }
        } catch (Exception | OutOfMemoryError e) { /* kaputt oder mit Kennwort: wie ohne Code */ }
        return neu > 0 ? neu : alt > 0 ? -1 : 0;
    }

    /** Eine Seite gross genug rechnen und den Code darauf suchen; reicht der Speicher nicht, kleiner. */
    static com.google.zxing.Result seite(android.graphics.pdf.PdfRenderer pdf, int i) {
        for (int w : new int[]{1700, 1100}) {
            Bitmap b = null;
            try (android.graphics.pdf.PdfRenderer.Page s = pdf.openPage(i)) {
                int h = Math.min(2 * w, Math.round(w * (float) s.getHeight() / s.getWidth()));
                b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                b.eraseColor(0xffffffff);
                s.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                int[] px = new int[w * h];
                b.getPixels(px, 0, w, 0, 0, w, h);
                b.recycle(); b = null;
                com.google.zxing.Result r = Seite.code(px, w, h);
                if (r != null) return r;
            } catch (OutOfMemoryError e) { /* naechste Groesse */ }
            finally { if (b != null) b.recycle(); }
        }
        return null;
    }
}
