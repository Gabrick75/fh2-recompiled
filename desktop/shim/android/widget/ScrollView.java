package android.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

import com.forzahorizon2.desktop.Host;

public class ScrollView extends FrameLayout {
    private int scroll, target;
    private boolean gliding;

    public ScrollView(Context context) {
        super(context);
    }

    public void setVerticalScrollBarEnabled(boolean enabled) {}
    public void setVerticalFadingEdgeEnabled(boolean enabled) {}
    public void setFadingEdgeLength(int length) {}
    public int getScrollY() { return scroll; }

    public void scrollTo(int x, int y) {
        scroll = target = clamp(y);
        invalidate();
    }

    /** The wheel: glides there. */
    public void glideBy(float by) {
        target = clamp(Math.round(target + by));
        if (gliding || target == scroll) return;
        gliding = true;
        Host.animate((now, finished) -> {
            int step = Math.round((target - scroll) * 0.28f);
            scroll = step == 0 ? target : scroll + step;
            invalidate();
            if (scroll == target) {
                gliding = false;
                finished.run();
            }
        });
    }

    public boolean canScroll() {
        return !children.isEmpty() && range() > 0;
    }

    /** Scrolls just enough to show what is between these heights of the content. */
    public void reveal(int from, int to) {
        int room = getHeight() - dp(24);
        if (from < scroll + dp(24)) glideBy(from - dp(24) - target);
        else if (to > scroll + room) glideBy(to - room - target);
    }

    private int range() {
        return children.get(0).getMeasuredHeight() + paddingTop + paddingBottom - getHeight();
    }

    private int clamp(int y) {
        return children.isEmpty() ? 0 : Math.max(0, Math.min(Math.max(0, range()), y));
    }

    @Override
    public int scrollOffset() { return scroll; }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int height = 0, width = 0;
        for (View child : children) {
            measureChild(child, widthSpec, 0, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0);
            height = Math.max(height, child.getMeasuredHeight());
            width = Math.max(width, child.getMeasuredWidth());
        }
        setMeasuredDimension(resolveSize(width + paddingLeft + paddingRight, widthSpec),
                resolveSize(height + paddingTop + paddingBottom, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        scroll = clamp(scroll);
        target = clamp(target);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), getHeight());
        canvas.translate(0, -scroll);
        super.dispatchDraw(canvas);
        canvas.restore();
    }
}
