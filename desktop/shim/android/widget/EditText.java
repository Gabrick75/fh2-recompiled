package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.text.Editable;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.Gravity;

import com.forzahorizon2.desktop.Host;

import java.awt.Graphics2D;
import java.awt.event.KeyEvent;

/** One line or a few, with the caret always at the end; what is typed over a fresh selection replaces it all. */
public class EditText extends TextView {
    private static final class Text extends SpannableStringBuilder implements Editable {
        Text(CharSequence text) {
            super(text);
        }
    }

    private InputFilter[] filters = {};
    private String hint = "", error;
    private boolean multiline, selectOnFocus, allSelected;
    private int minLines = 1, line = 0xFF9A9AA2;

    public EditText(Context context) {
        super(context);
        setPadding(dp(4), dp(10), dp(4), dp(11));
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
    }

    @Override
    public Editable getText() { return new Text(super.getText().toString()); }

    public void setFilters(InputFilter[] filters) { this.filters = filters; }
    public void setHint(CharSequence hint) { this.hint = hint.toString(); }
    public void setHintTextColor(int color) {}
    public void setSelectAllOnFocus(boolean select) { selectOnFocus = select; }
    public void setInputType(int type) { multiline = (type & android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0; }
    public void setMinLines(int lines) { minLines = lines; }
    public void setMaxLines(int lines) {}

    @Override
    public void setBackgroundTintList(ColorStateList tint) { line = tint.getColorForState(new int[0], line); }

    public void setError(CharSequence error) {
        this.error = error == null ? null : error.toString();
        if (error != null) Host.toast(this.error, 3000);
        invalidate();
    }

    @Override
    public boolean isInteractive() { return true; }

    @Override
    protected boolean drawsOwnFocus() { return true; }  // the line under the text

    @Override
    public boolean requestFocus() {
        Host.focus(this);
        allSelected = selectOnFocus;
        return true;
    }

    @Override
    public boolean performClick() {
        Host.focus(this);
        allSelected = false;
        invalidate();
        return true;
    }

    /** From Host, a typed character or a paste. */
    public void type(String typed) {
        String old = super.getText().toString();
        if (allSelected) old = "";
        allSelected = false;
        CharSequence add = typed;
        Spanned before = new SpannableStringBuilder(old);
        for (InputFilter filter : filters) {
            CharSequence kept = filter.filter(add, 0, add.length(), before, old.length(), old.length());
            if (kept != null) add = kept;
        }
        setError(null);
        setText(old + add);
    }

    /** True when the key was for the text. */
    public boolean key(KeyEvent event) {
        String old = super.getText().toString();
        switch (event.getKeyCode()) {
            case KeyEvent.VK_BACK_SPACE:
                if (allSelected) setText("");
                else if (!old.isEmpty()) {
                    int end = event.isControlDown() ? old.stripTrailing().lastIndexOf(' ') + 1
                            : old.offsetByCodePoints(old.length(), -1);
                    setText(old.substring(0, end));
                }
                allSelected = false;
                return true;
            case KeyEvent.VK_DELETE:
                if (allSelected) setText("");
                allSelected = false;
                return true;
            case KeyEvent.VK_ENTER:
                if (!multiline) return false;
                type("\n");
                return true;
            case KeyEvent.VK_A:
                if (!event.isControlDown()) return false;
                allSelected = true;
                invalidate();
                return true;
            case KeyEvent.VK_V:
                if (!event.isControlDown()) return false;
                String pasted = Host.clipboard();
                if (pasted != null) type(multiline ? pasted : pasted.replace('\n', ' '));
                return true;
            default:
                return false;
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);
        int least = Math.round(minLines * 1.172f * textSize()) + paddingTop + paddingBottom;
        if (measuredHeight < least) setMeasuredDimension(measuredWidth, resolveSize(least, heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight(), room = w - paddingLeft - paddingRight;
        String text = super.getText().toString();
        java.awt.Font font = typeface().awt(textSize());
        Graphics2D g = canvas.awt();
        if (allSelected && !text.isEmpty()) {
            g.setColor(new java.awt.Color(0x66E6007E, true));
            g.fillRect(paddingLeft, paddingTop, Math.min(room, textWidth(room)), textHeight(room));
        }
        if (text.isEmpty() && !hint.isEmpty()) {
            g.setColor(new java.awt.Color(0x80FFFFFF, true));
            g.setFont(font);
            g.drawString(hint, paddingLeft, paddingTop + 1.0562f * textSize());
        }
        super.onDraw(canvas);
        g = canvas.awt();
        g.setColor(new java.awt.Color(error != null ? 0xFFFF6B6B : isFocused() ? line : 0xFF77777F, true));
        int thick = dp(isFocused() ? 2 : 1);
        g.fillRect(paddingLeft, h - dp(7) - thick, room, thick);
        if (isFocused() && !allSelected && System.currentTimeMillis() / 530 % 2 == 0) {
            String last = text.substring(text.lastIndexOf('\n') + 1);
            float x = multiline ? lastLineEnd(room)
                    : Math.min(room, (float) font.getStringBounds(last, g.getFontRenderContext()).getWidth());
            g.fillRect(paddingLeft + Math.round(x), paddingTop + textHeight(room) - Math.round(1.25f * textSize()), dp(1.5f),
                    Math.round(1.15f * textSize()));
        }
    }
}
