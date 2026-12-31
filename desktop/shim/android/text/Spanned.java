package android.text;

import java.util.List;

public interface Spanned extends CharSequence {
    int SPAN_EXCLUSIVE_EXCLUSIVE = 0x21;

    final class Span {
        public int start, end;
        public Integer color;
        public boolean bold;
    }

    List<Span> spans();

    default boolean isBold(int at) {
        for (Span span : spans()) if (span.bold && at >= span.start && at < span.end) return true;
        return false;
    }
}
