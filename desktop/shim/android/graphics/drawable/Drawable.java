package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Rect;

public abstract class Drawable {
    private final Rect bounds = new Rect(-1, -1, -1, -1);
    private int[] state = {};

    public abstract void draw(Canvas canvas);
    public void setAlpha(int alpha) {}
    public void setColorFilter(ColorFilter filter) {}
    public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    protected void onBoundsChange(Rect bounds) {}
    protected boolean onStateChange(int[] state) { return false; }
    public boolean isStateful() { return false; }
    public void getOutline(Outline outline) {}
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }

    public final Rect getBounds() {
        return bounds;
    }

    public final void setBounds(int l, int t, int r, int b) {
        if (bounds.left == l && bounds.top == t && bounds.right == r && bounds.bottom == b) return;
        bounds.set(l, t, r, b);
        onBoundsChange(bounds);
    }

    public final boolean setState(int[] next) {
        if (java.util.Arrays.equals(state, next)) return false;
        state = next;
        return onStateChange(next);
    }

    public void invalidateSelf() {
        com.forzahorizon2.desktop.Host.invalidate();
    }
}
