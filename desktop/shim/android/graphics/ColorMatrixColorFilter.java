package android.graphics;

public class ColorMatrixColorFilter extends ColorFilter {
    private final float saturation;

    public ColorMatrixColorFilter(ColorMatrix matrix) {
        saturation = matrix.saturation;
    }

    @Override
    public int apply(int argb) {
        float r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
        float grey = (0.213f * r + 0.715f * g + 0.072f * b) * (1 - saturation);
        return argb & 0xFF000000 | clamp(grey + r * saturation) << 16 | clamp(grey + g * saturation) << 8
                | clamp(grey + b * saturation);
    }

    private static int clamp(float value) {
        return Math.max(0, Math.min(255, Math.round(value)));
    }
}
