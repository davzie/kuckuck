package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.content.Intent;

/**
 * Verzahnung der eigenen Apps: eine Absicht (anrufen, SMS, Kontakt speichern …) geht zuerst an die eigene App,
 * falls sie installiert ist und die Absicht annimmt; sonst allgemein ans System (Punkts App).
 * Ohne das fragt Android „Aktion durchfuehren mit …“, solange Punkts Telefon/SMS/Kontakte noch eingeschaltet sind.
 */
public final class Apps {
    public static final String TELEFON = "de.schlenstedt.mp02.telefon", NACHRICHTEN = "de.schlenstedt.mp02.nachrichten",
        KONTAKTE = "de.schlenstedt.mp02.kontakte", NOTIZEN = "de.schlenstedt.mp02.notizen", WECKER = "de.schlenstedt.mp02.wecker",
        KARTE = "de.schlenstedt.mp02.karte"; // Karten: Karte, Wege, Bus und Bahn, Abfahrten (frueher zwei Apps)

    private Apps() { }

    /** Startet i bevorzugt in der App paket; false, wenn niemand die Absicht annimmt. */
    public static boolean starte(Context c, Intent i, String paket) {
        boolean neu = !(c instanceof android.app.Activity);
        if (paket != null) {
            try {
                Intent j = new Intent(i).setPackage(paket);
                if (c.getPackageManager().resolveActivity(j, 0) != null) {
                    if (neu) j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    c.startActivity(j);
                    return true;
                }
            } catch (Exception ignored) { }
        }
        try {
            Intent j = new Intent(i);
            if (neu) j.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(j);
            return true;
        } catch (Exception e) { return false; }
    }
}
