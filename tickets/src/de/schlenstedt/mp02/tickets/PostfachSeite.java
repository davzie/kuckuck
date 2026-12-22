package de.schlenstedt.mp02.tickets;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.schlenstedt.mp02.ui.Eingabe;
import de.schlenstedt.mp02.ui.Punkt;

/** Postfach einrichten, gesetzt wie die Anmeldung im Kalender: gewaehlte Zeile 40 weiss, die anderen 24 grau, „Speichern“ als Zeile. */
final class PostfachSeite extends LinearLayout {
    private final TextView titel;
    private final Eingabe adresse, passwort, server;
    private final TextView speichern;

    PostfachSeite(Context c, Runnable fertig) {
        super(c);
        float k = Punkt.scale(c);
        setOrientation(VERTICAL);
        setBackgroundColor(Punkt.BG);
        setPadding(0, (int) (14 * k), 0, 0);
        titel = new TextView(c);
        titel.setText(R.string.find_in_mail);
        titel.setTextColor(Punkt.FG); titel.setTypeface(Punkt.FONT);
        titel.setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * k);
        titel.setPadding((int) ((Punkt.FOCUS_X + 3) * k), 0, (int) (6 * k), (int) (4 * k));
        titel.setSingleLine(true);
        addView(titel);
        adresse = feld(R.string.mail_address, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        passwort = feld(R.string.app_password, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        server = feld(R.string.server_auto, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        speichern = new TextView(c);
        speichern.setText(R.string.save); speichern.setTypeface(Punkt.FONT);
        speichern.setFocusable(true); speichern.setDefaultFocusHighlightEnabled(false);
        dazu(speichern);
        OnKeyListener ok = (v, t, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN || t != KeyEvent.KEYCODE_DPAD_CENTER && t != KeyEvent.KEYCODE_ENTER) return false;
            if (v != speichern) { getChildAt(indexOfChild(v) + 1).requestFocus(); return true; }
            if (Postfach.setzen(getContext(), adresse.getText().toString(), passwort.getText().toString(), server.getText().toString())) { fertig.run(); return true; }
            titel.setText(R.string.incomplete);
            (adresse.getText().toString().indexOf('@') < 1 ? adresse : passwort).requestFocus();
            return true;
        };
        for (int i = 1; i < getChildCount(); i++) getChildAt(i).setOnKeyListener(ok);
    }

    void start() { adresse.requestFocus(); }
    void tastaturWeg() { adresse.hideKeyboard(); }

    private Eingabe feld(int hinweis, int typ) {
        Eingabe e = new Eingabe(getContext(), getContext().getString(hinweis));
        e.setInputType(typ);
        e.setTypeface(Punkt.FONT); // setInputType stellt bei Passwoertern die Schrift um
        dazu(e);
        return e;
    }

    private void dazu(TextView v) {
        v.setOnFocusChangeListener((x, f) -> zeile(v, f));
        zeile(v, false);
        addView(v, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static void zeile(TextView v, boolean gewaehlt) {
        float k = Punkt.scale(v.getContext());
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, (gewaehlt ? Punkt.FOCUS_T : Punkt.ROW_T) * k);
        v.setTextColor(gewaehlt ? Punkt.FG : Punkt.DIM);
        if (v instanceof Eingabe) v.setHintTextColor(gewaehlt ? Punkt.FAINT : Punkt.DIM);
        v.setPadding((int) ((gewaehlt ? Punkt.FOCUS_X : Punkt.ROW_X) * k), 0, (int) (6 * k), 0);
        v.setMinHeight((int) ((gewaehlt ? Punkt.FOCUS_H : Punkt.ROW_H) * k));
    }
}
