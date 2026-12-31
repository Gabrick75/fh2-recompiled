package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

public class ColorDrawable extends Drawable {
    private final int color;

    public ColorDrawable(int color) {
        this.color = color;
    }

    @Override
    public void draw(Canvas canvas) {
        if (color >>> 24 == 0) return;
        Rect b = getBounds();
        java.awt.Graphics2D g = canvas.awt();
        g.setColor(new java.awt.Color(color, true));
        g.fillRect(b.left, b.top, b.width(), b.height());
    }
}
