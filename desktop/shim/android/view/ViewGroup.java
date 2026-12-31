package android.view;

import android.content.Context;
import android.graphics.Canvas;

import java.util.ArrayList;
import java.util.List;

public abstract class ViewGroup extends View implements ViewParent {
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;

        public int width, height;

        public LayoutParams(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin, topMargin, rightMargin, bottomMargin;

        public MarginLayoutParams(int width, int height) {
            super(width, height);
        }

        public void setMargins(int l, int t, int r, int b) {
            leftMargin = l;
            topMargin = t;
            rightMargin = r;
            bottomMargin = b;
        }

        public void setMarginStart(int margin) { leftMargin = margin; }

        public void copyFrom(LayoutParams other) {
            if (other instanceof MarginLayoutParams) {
                MarginLayoutParams m = (MarginLayoutParams) other;
                setMargins(m.leftMargin, m.topMargin, m.rightMargin, m.bottomMargin);
            }
        }
    }

    protected final List<View> children = new ArrayList<>();

    protected ViewGroup(Context context) {
        super(context);
    }

    protected abstract LayoutParams defaultParams();
    protected abstract LayoutParams adapt(LayoutParams params);

    public void addView(View child) {
        addView(child, child.params != null ? child.params : defaultParams());
    }

    public void addView(View child, LayoutParams params) {
        if (child.parent != null) throw new IllegalStateException("The view already has a parent");
        child.params = adapt(params);
        child.parent = this;
        children.add(child);
        requestLayout();
    }

    public void removeAllViews() {
        for (View child : children) child.parent = null;
        children.clear();
        requestLayout();
    }

    public int getChildCount() { return children.size(); }
    public View getChildAt(int index) { return index < 0 || index >= children.size() ? null : children.get(index); }
    public void setClipChildren(boolean clip) {}
    public void setClipToPadding(boolean clip) {}

    /** How far the children are scrolled up. */
    public int scrollOffset() { return 0; }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        for (View child : children) if (!child.isInteractive()) child.setPressed(pressed);
    }

    @Override
    public View findViewWithTag(Object tag) {
        if (tag.equals(getTag())) return this;
        for (View child : children) {
            View found = child.findViewWithTag(tag);
            if (found != null) return found;
        }
        return null;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        for (View child : new ArrayList<>(children)) child.draw(canvas);
    }

    protected static int childSpec(int parentSpec, int used, int wanted) {
        int mode = MeasureSpec.getMode(parentSpec);
        int room = Math.max(0, MeasureSpec.getSize(parentSpec) - used);
        if (wanted >= 0) return MeasureSpec.makeMeasureSpec(wanted, MeasureSpec.EXACTLY);
        if (mode == MeasureSpec.UNSPECIFIED) return MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        return MeasureSpec.makeMeasureSpec(room, wanted == LayoutParams.MATCH_PARENT ? mode : MeasureSpec.AT_MOST);
    }

    protected final void measureChild(View child, int widthSpec, int usedWidth, int heightSpec, int usedHeight) {
        MarginLayoutParams lp = (MarginLayoutParams) child.params;
        child.measure(childSpec(widthSpec, paddingLeft + paddingRight + lp.leftMargin + lp.rightMargin + usedWidth, lp.width),
                childSpec(heightSpec, paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin + usedHeight, lp.height));
    }
}
