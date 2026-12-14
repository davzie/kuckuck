package de.schlenstedt.mp02.tickets;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import de.schlenstedt.mp02.ui.Punkt;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Tickets: Wallet-Tickets (.pkpass) offline zeigen – Deutschlandticket, BahnCard, Fern- und Regionalverkehr.
 * Neue Tickets: .pkpass-Datei nach Download legen; die App uebernimmt sie beim Oeffnen.
 * Liste: Punkt = Code zeigen (volle Helligkeit), 0 zweimal = Ticket entfernen.
 */
public class MainActivity extends Activity {
    final List<Pass> passes = new ArrayList<>();
    Punkt.Liste liste;
    CodeView code;
    boolean confirm;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Punkt.fenster(this);
        liste = new Punkt.Liste(this);
        code = new CodeView(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(liste);
        root.addView(code);
        setContentView(root);
        code.setVisibility(View.GONE);
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
    }

    @Override protected void onResume() { super.onResume(); Punkt.fenster(this); importNew(); load(); if (code.getVisibility() == View.VISIBLE && !passes.isEmpty()) code.make(passes.get(liste.selected())); }

    File dir() { File d = new File(getFilesDir(), "passes"); d.mkdirs(); return d; }

    /** .pkpass aus Download uebernehmen (ein neueres Deutschlandticket ersetzt das alte gleichen Titels). */
    void importNew() {
        File[] fs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).listFiles();
        if (fs == null) return;
        int n = 0;
        for (File f : fs) {
            if (!f.getName().toLowerCase().endsWith(".pkpass")) continue;
            Pass p = Pass.read(f);
            if (p == null) continue;
            File dst = new File(dir(), System.currentTimeMillis() + "_" + n + ".pkpass");
            try (FileInputStream in = new FileInputStream(f); FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192]; int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                // erst nach erfolgreicher Kopie das alte Ticket gleichen Titels entfernen
                File[] olds = dir().listFiles();
                if (olds != null) for (File old : olds) {
                    if (old.equals(dst)) continue;
                    Pass o = Pass.read(old);
                    if (o != null && o.title.equals(p.title)) old.delete();
                }
                f.delete();
                n++;
            } catch (Exception ignored) { }
        }
        if (n > 0) liste.status(getString(R.string.tickets_imported, n));
        bilder(fs);
        abgleich();
    }

    boolean arbeitet;

    /** Bildschirmfotos von Tickets (PNG/JPG in Download): Code lesen und als Ticket ablegen; der Dateiname wird der Titel.
     *  So geht auch ein Deutschlandticket aus dem DB Navigator, das es nicht als Wallet-Datei gibt. */
    void bilder(File[] fs) {
        final List<File> bs = new ArrayList<>();
        // Bilder ohne Code nur einmal pruefen (Name + Aenderungszeit gemerkt), sonst liest jede Oeffnung alle Fotos neu
        final android.content.SharedPreferences sp = getSharedPreferences("tickets", MODE_PRIVATE);
        final java.util.Set<String> ohne = new java.util.HashSet<>(sp.getStringSet("ohneCode", new java.util.HashSet<String>()));
        for (File f : fs) { String nm = f.getName().toLowerCase(); if ((nm.endsWith(".png") || nm.endsWith(".jpg") || nm.endsWith(".jpeg")) && !ohne.contains(f.getName() + f.lastModified())) bs.add(f); }
        if (bs.isEmpty() || arbeitet) return;
        arbeitet = true;
        liste.status(getString(R.string.reading_image));
        new Thread(() -> {
            int ok = 0;
            for (File f : bs) {
                com.google.zxing.Result r = lesen(f);
                if (r == null) { ohne.add(f.getName() + f.lastModified()); continue; }
                String fmt;
                switch (r.getBarcodeFormat()) {
                    case AZTEC: fmt = "PKBarcodeFormatAztec"; break;
                    case PDF_417: fmt = "PKBarcodeFormatPDF417"; break;
                    case CODE_128: fmt = "PKBarcodeFormatCode128"; break;
                    default: fmt = "PKBarcodeFormatQR";
                }
                String titel = f.getName().replaceAll("\\.[A-Za-z]+$", "").replace('_', ' ').trim();
                File dst = new File(dir(), System.currentTimeMillis() + "_b" + ok + ".pkpass");
                if (!Pass.schreiben(dst, titel, fmt, r.getText())) continue;
                File[] olds = dir().listFiles();
                if (olds != null) for (File old : olds) {
                    if (old.equals(dst)) continue;
                    Pass o = Pass.read(old);
                    if (o != null && o.title.equals(titel)) old.delete();
                }
                f.delete();
                ok++;
            }
            sp.edit().putStringSet("ohneCode", ohne).apply();
            final int n = ok;
            runOnUiThread(() -> { arbeitet = false; if (isFinishing()) return; load(); liste.status(n > 0 ? getString(R.string.tickets_imported, n) : getString(R.string.no_code_in_image)); });
        }).start();
    }

    /** Strichcode im Bild suchen: erst in voller Groesse, dann halb (grosse Fotos, wenig Speicher). */
    static com.google.zxing.Result lesen(File f) {
        for (int teil = 1; teil <= 4; teil *= 2) {
            Bitmap b = null;
            try {
                android.graphics.BitmapFactory.Options op = new android.graphics.BitmapFactory.Options();
                op.inSampleSize = teil;
                b = android.graphics.BitmapFactory.decodeFile(f.getPath(), op);
                if (b == null) return null;
                int w = b.getWidth(), hh = b.getHeight();
                int[] px = new int[w * hh];
                b.getPixels(px, 0, w, 0, 0, w, hh);
                Map<com.google.zxing.DecodeHintType, Object> hints = new EnumMap<>(com.google.zxing.DecodeHintType.class);
                hints.put(com.google.zxing.DecodeHintType.TRY_HARDER, Boolean.TRUE);
                hints.put(com.google.zxing.DecodeHintType.CHARACTER_SET, "ISO-8859-1");
                hints.put(com.google.zxing.DecodeHintType.POSSIBLE_FORMATS, Arrays.asList(BarcodeFormat.AZTEC, BarcodeFormat.QR_CODE, BarcodeFormat.PDF_417, BarcodeFormat.CODE_128));
                // erst den Code im Bild suchen und ausschneiden (der Aztec-Leser braucht ihn bildfuellend), sonst das ganze Bild
                int[] kk = Sucher.kasten(px, w, hh);
                if (kk != null) {
                    try {
                        int[] cc = new int[kk[2] * kk[3]];
                        for (int y = 0; y < kk[3]; y++) System.arraycopy(px, (kk[1] + y) * w + kk[0], cc, y * kk[2], kk[2]);
                        return new com.google.zxing.MultiFormatReader().decode(new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(kk[2], kk[3], cc))), hints);
                    } catch (Exception e) { /* dann das ganze Bild */ }
                }
                return new com.google.zxing.MultiFormatReader().decode(new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(w, hh, px))), hints);
            } catch (OutOfMemoryError | Exception e) { /* naechste Groesse */ }
            finally { if (b != null) b.recycle(); }
        }
        return null;
    }

    /** Tickets mit Wallet-Webdienst beim Oeffnen auffrischen, hoechstens alle 12 Stunden (kein Hintergrunddienst). */
    void abgleich() {
        final android.content.SharedPreferences sp = getSharedPreferences("tickets", MODE_PRIVATE);
        if (System.currentTimeMillis() - sp.getLong("abgleich", 0) < 12 * 3600000L) return;
        sp.edit().putLong("abgleich", System.currentTimeMillis()).apply();
        new Thread(() -> {
            boolean neu = false;
            File[] fs = dir().listFiles();
            if (fs != null) for (File f : fs) { if (!f.getName().endsWith(".pkpass")) continue; Pass p = Pass.read(f); if (p != null && !p.expired() && p.abgleichen()) neu = true; }
            if (neu) runOnUiThread(() -> { if (!isFinishing()) load(); });
        }).start();
    }

    void load() {
        passes.clear();
        File[] fs = dir().listFiles();
        if (fs != null) { Arrays.sort(fs); for (File f : fs) { Pass p = Pass.read(f); if (p != null) passes.add(p); } }
        List<Punkt.Item> it = new ArrayList<>();
        for (Pass p : passes) it.add(new Punkt.Item(p.title, p.expired() ? getString(R.string.expired) : p.sub(this), p));
        if (it.isEmpty()) it.add(new Punkt.Item(getString(R.string.no_tickets), getString(R.string.no_tickets_sub), null));
        liste.set(it, liste.selected());
    }

    void show(boolean c) {
        code.setVisibility(c ? View.VISIBLE : View.GONE);
        liste.setVisibility(c ? View.GONE : View.VISIBLE);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = c ? 1f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; // Lesegeraete brauchen Kontrast
        getWindow().setAttributes(lp);
        if (c) { getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); code.make(passes.get(liste.selected())); }
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override public boolean onKeyDown(int c, KeyEvent e) {
        if (code.getVisibility() == View.VISIBLE) {
            if (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER) { show(false); return true; }
            return super.onKeyDown(c, e);
        }
        if (c != KeyEvent.KEYCODE_0 && confirm) { confirm = false; liste.status(""); } // Rueckfrage verfaellt
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: liste.move(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: liste.move(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                if (!passes.isEmpty()) show(true);
                return true;
            case KeyEvent.KEYCODE_0:
                if (passes.isEmpty()) return true;
                if (confirm) { passes.get(liste.selected()).file.delete(); confirm = false; liste.status(getString(R.string.removed)); load(); }
                else { confirm = true; liste.status(getString(R.string.again_0_to_remove)); }
                return true;
            default: return super.onKeyDown(c, e);
        }
    }

    /** Code schwarz auf weiss, so gross wie moeglich; Titel klein darunter.
     *  Mit Androids Farbumkehr (Helfer: "Hell, umgekehrt") wird umgekehrt gezeichnet, damit auf dem Bildschirm
     *  trotzdem dunkle Striche auf hellem Grund stehen – Lesegeraete an der Sperre lesen umgekehrte Codes oft nicht. */
    final class CodeView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bitmap bmp;
        String title = "", err = "";
        int dunkel = 0xff000000, hell = 0xffffffff;

        CodeView(Context c) { super(c); setDefaultFocusHighlightEnabled(false); p.setTypeface(Punkt.FONT); }

        void make(Pass pass) {
            title = pass.title;
            err = "";
            bmp = null;
            boolean umgekehrt = false;
            try { umgekehrt = android.provider.Settings.Secure.getInt(getContentResolver(), "accessibility_display_inversion_enabled", 0) == 1; } catch (Exception ignored) { }
            dunkel = umgekehrt ? 0xffffffff : 0xff000000;
            hell = umgekehrt ? 0xff000000 : 0xffffffff;
            // Beim ersten Oeffnen ist die Ansicht noch nicht vermessen (Breite 0): dann Bildschirmmasse nehmen
            int W = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
            int H = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
            int size = Math.min(W, H); // volle Hoehe: grosse Kaestchen sind fuer Lesegeraete wichtiger als der Titel
            if (size <= 0) size = 210;
            try {
                BarcodeFormat f;
                switch (pass.format) {
                    case "PKBarcodeFormatAztec": f = BarcodeFormat.AZTEC; break;
                    case "PKBarcodeFormatPDF417": f = BarcodeFormat.PDF_417; break;
                    case "PKBarcodeFormatCode128": f = BarcodeFormat.CODE_128; break;
                    default: f = BarcodeFormat.QR_CODE;
                }
                Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
                hints.put(EncodeHintType.CHARACTER_SET, pass.encoding);
                hints.put(EncodeHintType.MARGIN, 1);
                int w = f == BarcodeFormat.PDF_417 || f == BarcodeFormat.CODE_128 ? W - 16 : size;
                int h = f == BarcodeFormat.CODE_128 ? size / 3 : size;
                BitMatrix m = new MultiFormatWriter().encode(pass.message, f, w, h, hints);
                int mw = m.getWidth(), mh = m.getHeight();
                int[] px = new int[mw * mh];
                for (int y = 0; y < mh; y++)
                    for (int x = 0; x < mw; x++)
                        px[y * mw + x] = m.get(x, y) ? dunkel : hell;
                bmp = Bitmap.createBitmap(mw, mh, Bitmap.Config.RGB_565);
                bmp.setPixels(px, 0, mw, 0, 0, mw, mh);
            } catch (Exception ex) { err = getString(R.string.code_unreadable); }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(hell);
            float tz = 15 * Punkt.scale(getContext());
            boolean platz = bmp == null || bmp.getHeight() <= getHeight() - tz - 10; // Titel nur, wenn er den Code nicht verkleinert
            if (bmp != null) c.drawBitmap(bmp, (getWidth() - bmp.getWidth()) / 2f, platz ? 4 : (getHeight() - bmp.getHeight()) / 2f, null);
            p.setColor(dunkel);
            p.setTextSize(tz);
            String t = err.isEmpty() ? title : err;
            if (platz || !err.isEmpty()) c.drawText(Punkt.fit(p, t, getWidth() - 10), 5, getHeight() - 5, p);
        }
    }
}
