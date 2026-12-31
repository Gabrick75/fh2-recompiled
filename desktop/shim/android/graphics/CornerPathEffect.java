package android.graphics;

import java.awt.geom.Path2D;
import java.util.List;

/** Rounds a polygon's corners the way Skia does: straight up to `radius` from each corner, then a quadratic to it. */
public class CornerPathEffect extends PathEffect {
    private final float radius;

    public CornerPathEffect(float radius) {
        this.radius = radius;
    }

    void append(List<float[]> points, Path2D out) {
        int n = points.size();
        for (int i = 0; i < n; i++) {
            float[] a = points.get(i), b = points.get((i + 1) % n), c = points.get((i + 2) % n);
            float[] in = step(a, b), next = step(b, c);
            if (i == 0) out.moveTo(a[0] + in[0], a[1] + in[1]);
            out.lineTo(b[0] - in[0], b[1] - in[1]);
            out.quadTo(b[0], b[1], b[0] + next[0], b[1] + next[1]);
        }
        out.closePath();
    }

    private float[] step(float[] a, float[] b) {
        float dx = b[0] - a[0], dy = b[1] - a[1];
        float length = (float) Math.hypot(dx, dy);
        float part = length <= radius * 2 ? 0.5f : radius / length;
        return new float[] {dx * part, dy * part};
    }
}
