package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

import java.util.ArrayList;
import java.util.List;

public class StateListDrawable extends Drawable {
    private final List<int[]> states = new ArrayList<>();
    private final List<Drawable> drawables = new ArrayList<>();
    private Drawable shown, leaving;
    private int fade;
    private long leftAt;

    public void addState(int[] state, Drawable drawable) {
        states.add(state);
        drawables.add(drawable);
        onStateChange(new int[0]);
    }

    public void setExitFadeDuration(int ms) { fade = ms; }

    @Override
    public boolean isStateful() { return true; }

    @Override
    protected boolean onStateChange(int[] state) {
        for (int i = 0; i < states.size(); i++) {
            if (!android.content.res.ColorStateList.matches(states.get(i), state)) continue;
            if (shown == drawables.get(i)) return false;
            leaving = shown;
            leftAt = System.nanoTime();
            shown = drawables.get(i);
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (leaving != null) {
            float left = 1 - (System.nanoTime() - leftAt) / 1e6f / Math.max(1, fade);
            if (left > 0) {
                canvas.save();
                canvas.multiplyAlpha(left);
                leaving.setBounds(b.left, b.top, b.right, b.bottom);
                leaving.draw(canvas);
                canvas.restore();
                invalidateSelf();
            } else {
                leaving = null;
            }
        }
        if (shown == null) return;
        shown.setBounds(b.left, b.top, b.right, b.bottom);
        shown.draw(canvas);
    }
}
