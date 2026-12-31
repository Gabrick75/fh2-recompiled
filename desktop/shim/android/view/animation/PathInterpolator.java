package android.view.animation;

/** A cubic Bezier from (0, 0) to (1, 1). */
public class PathInterpolator implements Interpolator {
    private final float x1, y1, x2, y2;

    public PathInterpolator(float x1, float y1, float x2, float y2) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
    }

    @Override
    public float getInterpolation(float input) {
        if (input <= 0) return 0;
        if (input >= 1) return 1;
        float low = 0, high = 1;
        for (int i = 0; i < 20; i++) {
            float t = (low + high) / 2;
            if (at(x1, x2, t) < input) low = t;
            else high = t;
        }
        return at(y1, y2, (low + high) / 2);
    }

    private static float at(float a, float b, float t) {
        float u = 1 - t;
        return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t;
    }
}
