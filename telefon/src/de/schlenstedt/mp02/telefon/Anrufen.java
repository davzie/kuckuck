package de.schlenstedt.mp02.telefon;

import android.app.Activity;
import android.os.Bundle;

/** ACTION_CALL von anderen Apps (z. B. Kontakte): gleich waehlen und verschwinden. */
public class Anrufen extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent().getData() != null) MainActivity.waehlen(this, getIntent().getData().getSchemeSpecificPart());
        finish();
    }
}
