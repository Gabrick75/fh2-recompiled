package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.text.AttributedCharacterIterator;
import java.text.AttributedString;
import java.util.ArrayList;
import java.util.List;

public class TextView extends View {
    // Roboto's line, in ems: the distance between baselines, and the extra room Android leaves over the first line
    // and under the last (includeFontPadding).
    private static final float ASCENT = 0.9277f, DESCENT = 0.2441f, TOP = 1.0562f, BOTTOM = 0.271f;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private static final Font FALLBACK = new Font(Font.SANS_SERIF, Font.PLAIN, 1);  // the system's: symbols, Japanese

    private CharSequence text = "";
    private ColorStateList color = ColorStateList.valueOf(0xFFE6E1E5);
    private Typeface typeface = Typeface.DEFAULT;
    private float size, letterSpacing, lineAdd, lineTimes = 1f;
    protected int gravity = Gravity.TOP | Gravity.START;
    private boolean singleLine, allCaps;
    private TextUtils.TruncateAt ellipsize;

    private List<TextLayout> lines;
    private int linesWidth = -1;
    private int linesColor;

    public TextView(Context context) {
        super(context);
        size = 14 * density();
    }

    public void setText(CharSequence value) {
        String now = value == null ? "" : value.toString();
        boolean same = now.equals(text.toString()) && !(value instanceof Spanned) && !(text instanceof Spanned);
        text = value == null ? "" : value;
        if (!same) changed();
    }

    public CharSequence getText() { return text; }

    public void setTextSize(int unit, float value) {
        size = unit == TypedValue.COMPLEX_UNIT_SP ? value * density() : value;
        changed();
    }

    public void setTextColor(int color) { setTextColor(ColorStateList.valueOf(color)); }

    public void setTextColor(ColorStateList color) {
        this.color = color;
        invalidate();
    }

    public void setTypeface(Typeface typeface) {
        this.typeface = typeface;
        changed();
    }

    public void setLetterSpacing(float ems) {
        letterSpacing = ems;
        changed();
    }

    public void setLineSpacing(float add, float times) {
        lineAdd = add;
        lineTimes = times;
        changed();
    }

    public void setGravity(int gravity) {
        if ((gravity & 0x07) == 0) gravity |= Gravity.START;
        if ((gravity & 0x70) == 0) gravity |= Gravity.TOP;
        this.gravity = gravity;
        invalidate();
    }

    public void setSingleLine(boolean single) {
        singleLine = single;
        changed();
    }

    public void setAllCaps(boolean caps) {
        allCaps = caps;
        changed();
    }

    public void setEllipsize(TextUtils.TruncateAt where) { ellipsize = where; }
    public void setTextIsSelectable(boolean selectable) {}

    protected float textSize() { return size; }
    protected Typeface typeface() { return typeface; }
    protected int textColor() { return color.getColorForState(drawableState(), 0xFFFFFFFF); }

    private void changed() {
        lines = null;
        requestLayout();
    }

    // ---- Lines -----------------------------------------------------------------------------------------------------

    private AttributedString attributed(String string) {
        AttributedString styled = new AttributedString(string);
        Font font = typeface.awt(size), bold = typeface.bold().awt(size), fallback = FALLBACK.deriveFont(size);
        Spanned spans = text instanceof Spanned && text.length() == string.length() ? (Spanned) text : null;
        int start = 0;
        Font running = null;
        for (int i = 0; i <= string.length(); i++) {
            Font here = null;
            if (i < string.length()) {
                Font wanted = spans != null && spans.isBold(i) ? bold : font;
                char c = string.charAt(i);
                here = Character.isWhitespace(c) || Character.isSurrogate(c) || wanted.canDisplay(c) ? wanted : fallback;
            }
            if (here == running) continue;
            if (running != null) {
                styled.addAttribute(TextAttribute.FONT, letterSpacing == 0 ? running
                        : running.deriveFont(java.util.Map.of(TextAttribute.TRACKING, letterSpacing)), start, i);
            }
            running = here;
            start = i;
        }
        if (spans != null) {
            for (Spanned.Span span : spans.spans()) {
                if (span.color != null && span.end > span.start) {
                    styled.addAttribute(TextAttribute.FOREGROUND, new java.awt.Color(span.color, true), span.start, span.end);
                }
            }
        }
        return styled;
    }

    private String shown() {
        String string = text.toString();
        return allCaps ? string.toUpperCase(java.util.Locale.getDefault()) : string;
    }

    /** Breaks the text for a width (a huge one: as long as it is). */
    private List<TextLayout> lines(int width) {
        if (lines != null && linesWidth == width) return lines;
        List<TextLayout> out = new ArrayList<>();
        String string = shown();
        if (singleLine) {
            String line = string.replace('\n', ' ');
            if (!line.isEmpty()) {
                TextLayout whole = new TextLayout(attributed(line).getIterator(), CONTEXT);
                if (ellipsize != null && whole.getAdvance() > width) {
                    int n = whole.hitTestChar(Math.max(0, width - size), 0).getInsertionIndex();
                    whole = new TextLayout(attributed(line.substring(0, Math.min(n, line.length())).trim() + "…")
                            .getIterator(), CONTEXT);
                }
                out.add(whole);
            }
        } else if (!string.isEmpty()) {
            AttributedString styled = attributed(string);
            int start = 0;
            while (start <= string.length()) {
                int end = string.indexOf('\n', start);
                if (end < 0) end = string.length();
                if (end == start) {
                    out.add(null);  // an empty line
                } else {
                    AttributedCharacterIterator paragraph = styled.getIterator(null, start, end);
                    LineBreakMeasurer measurer = new LineBreakMeasurer(paragraph, CONTEXT);
                    while (measurer.getPosition() < end) out.add(measurer.nextLayout(Math.max(1, width)));
                }
                start = end + 1;
            }
        }
        lines = out;
        linesWidth = width;
        return out;
    }

    private float pitch() {
        return Math.round((ASCENT + DESCENT) * size) * lineTimes + lineAdd;
    }

    protected int textWidth(int room) {
        float width = 0;
        for (TextLayout line : lines(room)) if (line != null) width = Math.max(width, line.getVisibleAdvance());
        return (int) Math.ceil(width);
    }

    protected int textHeight(int room) {
        int n = Math.max(1, lines(room).size());
        return Math.round((TOP + BOTTOM) * size + (n - 1) * pitch());
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int inside = paddingLeft + paddingRight + extraWidth();
        int room = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? 1 << 20
                : Math.max(0, MeasureSpec.getSize(widthSpec) - inside);
        int width = resolveSize(Math.max(minWidth, textWidth(room) + inside), widthSpec);
        setMeasuredDimension(width, resolveSize(Math.max(minHeight, textHeight(room) + paddingTop + paddingBottom), heightSpec));
    }

    /** Where the last line ends: the caret's place. */
    protected float lastLineEnd(int room) {
        List<TextLayout> all = lines(room);
        TextLayout last = all.isEmpty() || shown().endsWith("\n") ? null : all.get(all.size() - 1);
        return last == null ? 0 : last.getAdvance();
    }

    /** Room a button's icon takes beside the text. */
    protected int extraWidth() { return 0; }

    @Override
    public int getBaseline() {
        return textTop(measuredHeight) + Math.round(TOP * size);
    }

    private int textTop(int height) {
        int text = lines == null ? Math.round((TOP + BOTTOM) * size) : textHeight(linesWidth);
        return paddingTop + Math.max(0, Gravity.y(gravity, height - paddingTop - paddingBottom, text));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int room = getWidth() - paddingLeft - paddingRight - extraWidth();
        drawText(canvas, paddingLeft + extraWidth(), room);
    }

    protected void drawText(Canvas canvas, int x, int room) {
        // The measured lines still fit when the view got exactly the room it asked for.
        List<TextLayout> shown = lines != null && linesWidth >= room && textWidth(linesWidth) <= room ? lines : lines(room);
        Graphics2D g = canvas.awt();
        g.setColor(new java.awt.Color(textColor(), true));
        float y = textTop(getHeight()) + TOP * size;
        for (TextLayout line : shown) {
            if (line != null) {
                float free = room - line.getVisibleAdvance();
                int h = gravity & 0x07;
                line.draw(g, x + (h == Gravity.RIGHT ? free : h == Gravity.CENTER_HORIZONTAL ? free / 2 : 0), Math.round(y));
            }
            y += pitch();
        }
    }
}
