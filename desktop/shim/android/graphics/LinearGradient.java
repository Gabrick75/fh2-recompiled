package android.graphics;

public class LinearGradient extends Shader {
    final float x0, y0, x1, y1;
    final int from, to;

    public LinearGradient(float x0, float y0, float x1, float y1, int from, int to, TileMode tile) {
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.from = from;
        this.to = to;
    }

    java.awt.Paint awt(ColorFilter filter) {
        java.awt.Color a = new java.awt.Color(ColorFilter.apply(filter, from), true);
        java.awt.Color b = new java.awt.Color(ColorFilter.apply(filter, to), true);
        if (Math.abs(x1 - x0) + Math.abs(y1 - y0) < 0.01f) return b;
        return new java.awt.GradientPaint(x0, y0, a, x1, y1, b);
    }
}
