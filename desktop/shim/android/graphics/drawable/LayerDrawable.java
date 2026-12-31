package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

/** Layers over each other; one with a width of its own sits at the left edge (the only gravity in use). */
public class LayerDrawable extends Drawable {
    private final Drawable[] layers;
    private final int[] widths;

    public LayerDrawable(Drawable[] layers) {
        this.layers = layers;
        widths = new int[layers.length];
    }

    public void setLayerWidth(int index, int width) { widths[index] = width; }
    public void setLayerGravity(int index, int gravity) {}

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        for (int i = 0; i < layers.length; i++) {
            layers[i].setBounds(b.left, b.top, widths[i] > 0 ? b.left + widths[i] : b.right, b.bottom);
            layers[i].draw(canvas);
        }
    }
}
