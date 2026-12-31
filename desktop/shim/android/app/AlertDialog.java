package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.forzahorizon2.desktop.Host;

/** The system's dialog, in Android's dark look; Host puts it over a dimmed launcher. */
public class AlertDialog implements DialogInterface {
    private static final int SURFACE = 0xFF2B2930, TEXT = 0xFFE6E1E5, SOFT = 0xFFCAC4D0, BUTTON = 0xFFFF7AB8;

    private final Window window = new Window(null);
    private View view;
    private boolean cancelable = true, custom, showing;
    private OnShowListener shown;
    private OnDismissListener dismissed;
    private OnCancelListener cancelled;

    public Window getWindow() { return window; }
    public View view() { return view; }
    public boolean isCustom() { return custom; }
    public boolean isCancelable() { return cancelable; }
    public boolean isShowing() { return showing; }
    public void setOnShowListener(OnShowListener listener) { shown = listener; }
    public void setOnDismissListener(OnDismissListener listener) { dismissed = listener; }

    public void show() {
        if (showing) return;
        showing = true;
        Host.show(this);
        if (shown != null) shown.onShow(this);
    }

    @Override
    public void dismiss() {
        if (!showing) return;
        showing = false;
        Host.hide(this);
        if (dismissed != null) dismissed.onDismiss(this);
    }

    /** Escape, or a click outside. */
    public void cancel() {
        if (!cancelable || !showing) return;
        if (cancelled != null) cancelled.onCancel(this);
        dismiss();
    }

    public static class Builder {
        private final Context context;
        private final AlertDialog dialog = new AlertDialog();
        private CharSequence title, message;
        private CharSequence[] items;
        private DialogInterface.OnClickListener itemListener;
        private final CharSequence[] labels = new CharSequence[3];  // neutral, negative, positive: left to right
        private final DialogInterface.OnClickListener[] listeners = new DialogInterface.OnClickListener[3];
        private View custom;

        public Builder(Context context) {
            this.context = context;
        }

        public Builder(Context context, int theme) {
            this(context);
        }

        public Builder setTitle(CharSequence title) {
            this.title = title;
            return this;
        }

        public Builder setMessage(CharSequence message) {
            this.message = message;
            return this;
        }

        public Builder setView(View view) {
            custom = view;
            return this;
        }

        public Builder setCancelable(boolean cancelable) {
            dialog.cancelable = cancelable;
            return this;
        }

        public Builder setItems(CharSequence[] items, DialogInterface.OnClickListener listener) {
            this.items = items;
            itemListener = listener;
            return this;
        }

        private Builder button(int at, CharSequence label, DialogInterface.OnClickListener listener) {
            labels[at] = label;
            listeners[at] = listener;
            return this;
        }

        public Builder setNeutralButton(CharSequence label, DialogInterface.OnClickListener l) { return button(0, label, l); }
        public Builder setNegativeButton(CharSequence label, DialogInterface.OnClickListener l) { return button(1, label, l); }
        public Builder setPositiveButton(CharSequence label, DialogInterface.OnClickListener l) { return button(2, label, l); }

        public Builder setOnDismissListener(OnDismissListener listener) {
            dialog.dismissed = listener;
            return this;
        }

        public Builder setOnCancelListener(OnCancelListener listener) {
            dialog.cancelled = listener;
            return this;
        }

        private int dp(float value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

        private TextView text(CharSequence value, float size, int color, Typeface face) {
            TextView text = new TextView(context);
            text.setText(value);
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
            text.setTextColor(color);
            text.setTypeface(face);
            return text;
        }

        private StateListDrawable pressable(int radius) {
            StateListDrawable states = new StateListDrawable();
            GradientDrawable pressed = new GradientDrawable();
            pressed.setColor(0x22FFFFFF);
            pressed.setCornerRadius(radius);
            states.addState(new int[] {android.R.attr.state_pressed}, pressed);
            states.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
            return states;
        }

        public AlertDialog create() {
            Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
            Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean bare = title == null && message == null && items == null && labels[0] == null && labels[1] == null
                    && labels[2] == null;
            if (bare) {
                dialog.view = custom;
                dialog.custom = true;
                return dialog;
            }
            LinearLayout box = new LinearLayout(context);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, dp(22), 0, dp(14));
            GradientDrawable surface = new GradientDrawable();
            surface.setColor(SURFACE);
            surface.setCornerRadius(dp(26));
            box.setBackground(surface);
            if (title != null) {
                TextView head = text(title, 20, TEXT, medium);
                head.setPadding(dp(24), 0, dp(24), dp(12));
                box.addView(head);
            }
            LinearLayout body = new LinearLayout(context);
            body.setOrientation(LinearLayout.VERTICAL);
            if (message != null) {
                TextView words = text(message, 14.5f, SOFT, regular);
                words.setLineSpacing(0, 1.12f);
                words.setPadding(dp(24), 0, dp(24), dp(8));
                body.addView(words);
            }
            for (int i = 0; items != null && i < items.length; i++) {
                TextView item = text(items[i], 15.5f, TEXT, regular);
                item.setPadding(dp(24), dp(12), dp(24), dp(12));
                item.setBackground(pressable(0));
                int which = i;
                item.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (itemListener != null) itemListener.onClick(dialog, which);
                });
                body.addView(item);
            }
            if (custom != null) body.addView(custom);
            ScrollView scroll = new ScrollView(context);
            scroll.addView(body);
            box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
            dialog.scroll = scroll;
            LinearLayout buttons = new LinearLayout(context);
            buttons.setGravity(Gravity.CENTER_VERTICAL);
            buttons.setPadding(dp(16), dp(8), dp(16), 0);
            int[] which = {BUTTON_NEUTRAL, BUTTON_NEGATIVE, BUTTON_POSITIVE};
            for (int i = 0; i < 3; i++) {
                if (i == 1) buttons.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
                if (labels[i] == null) continue;
                TextView button = text(labels[i], 14, BUTTON, medium);
                button.setTextColor(ColorStateList.valueOf(BUTTON));
                button.setPadding(dp(12), dp(10), dp(12), dp(10));
                button.setBackground(pressable(dp(20)));
                int at = i;
                button.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (listeners[at] != null) listeners[at].onClick(dialog, which[at]);
                });
                buttons.addView(button);
            }
            if (labels[0] != null || labels[1] != null || labels[2] != null) box.addView(buttons);
            dialog.view = box;
            return dialog;
        }

        public AlertDialog show() {
            create().show();
            return dialog;
        }
    }

    private ScrollView scroll;

    /** Measures it for the room: a long text scrolls between the title and the buttons. */
    public void measure(int width, int most) {
        int exact = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        if (custom) {
            view.measure(exact, View.MeasureSpec.makeMeasureSpec(most, View.MeasureSpec.AT_MOST));
            return;
        }
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) scroll.getLayoutParams();
        params.height = -2;
        view.measure(exact, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int over = view.getMeasuredHeight() - most;
        if (over <= 0) return;
        params.height = Math.max(1, scroll.getMeasuredHeight() - over);
        view.measure(exact, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    }
}
