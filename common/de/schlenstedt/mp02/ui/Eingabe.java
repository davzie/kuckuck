package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/** Eingabezeile im Punkt-Stil (wie Punkts Suchfeld und „Notiz schreiben“): weisse Schrift, keine Linie, Hinweis blass, Tastatur TT9. */
public final class Eingabe extends EditText {
    public Eingabe(Context c, String hint) {
        super(c);
        setSingleLine(true);
        setTypeface(Punkt.FONT);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * Punkt.scale(c));
        setTextColor(Punkt.FG);
        setHintTextColor(Punkt.FAINT);
        setHint(hint);
        setBackground(null);   // Punkt zieht unter Eingabezeilen keine Linie (Suchfeld, Nummer hinzufuegen, Notiz)
        setDefaultFocusHighlightEnabled(false);
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        setImeOptions(EditorInfo.IME_ACTION_DONE);
    }

    public void hideKeyboard() {
        ((InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
    }
}
