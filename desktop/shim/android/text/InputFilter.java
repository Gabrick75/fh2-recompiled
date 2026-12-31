package android.text;

public interface InputFilter {
    CharSequence filter(CharSequence source, int start, int end, Spanned dest, int from, int to);

    class LengthFilter implements InputFilter {
        private final int max;

        public LengthFilter(int max) {
            this.max = max;
        }

        @Override
        public CharSequence filter(CharSequence source, int start, int end, Spanned dest, int from, int to) {
            int room = max - (dest.length() - (to - from));
            return room <= 0 ? "" : room >= end - start ? null : source.subSequence(start, start + room);
        }
    }
}
