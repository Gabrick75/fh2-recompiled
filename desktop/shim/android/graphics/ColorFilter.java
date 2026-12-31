package android.graphics;

public class ColorFilter {
    int apply(int argb) { return argb; }

    static int apply(ColorFilter filter, int argb) {
        return filter == null ? argb : filter.apply(argb);
    }
}
