package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

/** An image or a vector icon, optionally tinted. Not an Android class: the shim's bitmap and vector drawables. */
public abstract class ImageDrawable extends Drawable {
    protected Integer tint;

    public void setTint(Integer color) {
        tint = color;
    }

    /** Draws it over the bounds. */
    @Override
    public abstract void draw(Canvas canvas);

    public static final class Image extends ImageDrawable {
        public final java.awt.image.BufferedImage image;

        public Image(java.awt.image.BufferedImage image) {
            this.image = image;
        }

        @Override public int getIntrinsicWidth() { return image.getWidth(); }
        @Override public int getIntrinsicHeight() { return image.getHeight(); }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            canvas.awt().drawImage(image, b.left, b.top, b.width(), b.height(), null);
        }
    }
}
