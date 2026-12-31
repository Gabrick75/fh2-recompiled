package android.widget;

import android.content.Context;

public class Toast {
    public static final int LENGTH_SHORT = 0, LENGTH_LONG = 1;

    private final String text;
    private final int length;

    private Toast(String text, int length) {
        this.text = text;
        this.length = length;
    }

    public static Toast makeText(Context context, CharSequence text, int length) {
        return new Toast(text.toString(), length);
    }

    public void show() { com.forzahorizon2.desktop.Host.toast(text, length == LENGTH_LONG ? 3500 : 2000); }
}
