package de.schlenstedt.mp02.wecker;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.AlarmClock;
import java.util.List;

/**
 * Nimmt „Wecker stellen“ von anderen Apps an (Android-Absicht SET_ALARM), z. B. aus dem Waehlfeld wie bei Punkt:
 * „630“ eintippen, „Wecker stellen“ = Wecker um 6:30. Legt einen einmaligen Wecker an (oder schaltet einen gleichen ein)
 * und plant ihn; ohne Stunde oeffnet sich die Uhr.
 */
public class Stellen extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = getIntent();
        if (i != null && AlarmClock.ACTION_SET_TIMER.equals(i.getAction())) {   // Timer aus dem Waehlfeld (wie Punkt)
            int sek = i.getIntExtra(AlarmClock.EXTRA_LENGTH, 0);
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("timer", sek));
            finish();
            return;
        }
        int h = i == null ? -1 : i.getIntExtra(AlarmClock.EXTRA_HOUR, -1), m = i == null ? 0 : i.getIntExtra(AlarmClock.EXTRA_MINUTES, 0);
        if (h < 0 || h > 23 || m < 0 || m > 59) {   // ohne Zeit: neuen Wecker stellen (mit Namen, z. B. Erinnerung aus Notizen)
            String msg = i == null ? null : i.getStringExtra(AlarmClock.EXTRA_MESSAGE);
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("neu", msg == null ? "" : msg));
            finish();
            return;
        }
        // Wochentage (Calendar.SUNDAY..SATURDAY) in unsere Maske: Bit 0 = Montag
        int tage = 0;
        java.util.ArrayList<Integer> d = i.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS);
        if (d != null) for (Integer t : d) if (t != null && t >= 1 && t <= 7) tage |= 1 << ((t + 5) % 7);
        int vib = i.hasExtra(AlarmClock.EXTRA_VIBRATE) ? (i.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, true) ? 1 : 0) : -2;
        List<Plan.W> l = Plan.laden(this);
        Plan.W gleich = null;
        for (Plan.W w : l) if (w.h == h && w.m == m && w.tage == tage) gleich = w;
        if (gleich == null) {
            gleich = new Plan.W();
            gleich.id = Plan.neueId(this); gleich.h = h; gleich.m = m; gleich.tage = tage;
            String msg = i.getStringExtra(AlarmClock.EXTRA_MESSAGE); if (msg != null) gleich.name = msg;
            l.add(gleich);
        }
        gleich.an = true;
        if (vib != -2) gleich.vibration = vib;
        Plan.speichern(this, l);
        Plan.planen(this);
        setResult(RESULT_OK);
        // ohne Tage und ohne „still“: wie Punkt danach die Wiederholung abfragen
        if (d == null && !i.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("wiederholung", gleich.id));
        finish();
    }
}
