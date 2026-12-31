package android.text;

import java.util.ArrayList;
import java.util.List;

public class SpannableStringBuilder implements Spanned {
    private final StringBuilder text;
    private final List<Span> spans = new ArrayList<>();

    public SpannableStringBuilder(CharSequence text) {
        this.text = new StringBuilder(text);
        if (text instanceof Spanned) spans.addAll(((Spanned) text).spans());
    }

    public SpannableStringBuilder append(char c) {
        text.append(c);
        return this;
    }

    public SpannableStringBuilder append(CharSequence more) {
        text.append(more);
        return this;
    }

    public void setSpan(Object what, int start, int end, int flags) {
        Span span = new Span();
        span.start = start;
        span.end = end;
        if (what instanceof android.text.style.ForegroundColorSpan) span.color = ((android.text.style.ForegroundColorSpan) what).color;
        if (what instanceof android.text.style.StyleSpan) span.bold = (((android.text.style.StyleSpan) what).style & 1) != 0;
        spans.add(span);
    }

    @Override public List<Span> spans() { return spans; }
    @Override public int length() { return text.length(); }
    @Override public char charAt(int index) { return text.charAt(index); }
    @Override public CharSequence subSequence(int start, int end) { return text.subSequence(start, end); }
    @Override public String toString() { return text.toString(); }
}
