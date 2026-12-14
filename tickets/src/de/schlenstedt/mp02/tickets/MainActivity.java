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
            int size = Math.min(W, H) - 24;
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
            if (bmp != null) c.drawBitmap(bmp, (getWidth() - bmp.getWidth()) / 2f, 4, null);
            p.setColor(dunkel);
            p.setTextSize(15 * Punkt.scale(getContext()));
            String t = err.isEmpty() ? title : err;
            c.drawText(Punkt.fit(p, t, getWidth() - 10), 5, getHeight() - 5, p);
        }
    }
}
