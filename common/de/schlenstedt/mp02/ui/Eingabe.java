package de.schlenstedt.mp02.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.util.TypedValue;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/** Eingabezeile im Punkt-Stil (wie „Neue Notiz“): weisse Schrift, duenne graue Linie, Tastatur TT9. */
public final class Eingabe extends EditText {
    public Eingabe(Context c, String hint) {
        super(c);
        setSingleLine(true);
        setTypeface(Punkt.FONT);
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Punkt.ROW_T * Punkt.scale(c));
        setTextColor(Punkt.FG);
        setHintTextColor(Punkt.DIM);
        setHint(hint);
        setBackgroundTintList(ColorStateList.valueOf(Punkt.DIM));
        setDefaultFocusHighlightEnabled(false);
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        setImeOptions(EditorInfo.IME_ACTION_DONE);
    }

    public void hideKeyboard() {
        ((InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0);
    }
}
