package android.graphics;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1;

    public enum Style { FILL, STROKE, FILL_AND_STROKE }

    int color = 0xFF000000;
    Style style = Style.FILL;
    float strokeWidth;
    Shader shader;
    PathEffect effect;
    MaskFilter mask;
    ColorFilter filter;
    final java.util.Map<Path, Glow> glows = new java.util.WeakHashMap<>();

    /** A blurred shape kept until the shape or the color changes. */
    static final class Glow {
        int version, color;
        float x, y;
        java.awt.image.BufferedImage image;
    }

    public Paint() {}
    public Paint(int flags) {}

    public void setColor(int color) { this.color = color; }
    public void setAlpha(int alpha) { color = color & 0xFFFFFF | alpha << 24; }
    public void setStyle(Style style) { this.style = style; }
    public void setStrokeWidth(float width) { strokeWidth = width; }
    public float getStrokeWidth() { return strokeWidth; }

    public Shader setShader(Shader shader) {
        this.shader = shader;
        return shader;
    }

    public PathEffect setPathEffect(PathEffect effect) {
        this.effect = effect;
        return effect;
    }

    public MaskFilter setMaskFilter(MaskFilter mask) {
        this.mask = mask;
        return mask;
    }

    public ColorFilter setColorFilter(ColorFilter filter) {
        this.filter = filter;
        return filter;
    }
}
