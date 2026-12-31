package android.widget;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1;

    public static class LayoutParams extends MarginLayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;

        public float weight;

        public LayoutParams(int width, int height) {
            super(width, height);
        }

        public LayoutParams(int width, int height, float weight) {
            super(width, height);
            this.weight = weight;
        }
    }

    private int orientation = HORIZONTAL;
    private int gravity = Gravity.TOP | Gravity.START;
    private int above, below;  // the row's highest baseline and what hangs under it

    public LinearLayout(Context context) {
        super(context);
    }

    public void setOrientation(int orientation) {
        this.orientation = orientation;
        requestLayout();
    }

    public void setGravity(int gravity) {
        if ((gravity & 0x07) == 0) gravity |= Gravity.START;
        if ((gravity & 0x70) == 0) gravity |= Gravity.TOP;
        this.gravity = gravity;
        requestLayout();
    }

    @Override
    protected ViewGroup.LayoutParams defaultParams() {
        return new LayoutParams(orientation == VERTICAL ? LayoutParams.MATCH_PARENT : LayoutParams.WRAP_CONTENT,
                LayoutParams.WRAP_CONTENT);
    }

    @Override
    protected ViewGroup.LayoutParams adapt(ViewGroup.LayoutParams params) {
        if (params instanceof LayoutParams) return params;
        LayoutParams mine = new LayoutParams(params.width, params.height);
        mine.copyFrom(params);
        return mine;
    }

    private static LayoutParams lp(View child) {
        return (LayoutParams) child.getLayoutParams();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (orientation == VERTICAL) measureColumn(widthSpec, heightSpec);
        else measureRow(widthSpec, heightSpec);
    }

    private void measureColumn(int widthSpec, int heightSpec) {
        int used = 0, width = 0;
        float weights = 0;
        boolean exact = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY;
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = lp(child);
            weights += lp.weight;
            if (lp.weight > 0 && lp.height == 0 && exact) {
                used += lp.topMargin + lp.bottomMargin;
                continue;
            }
            int height = lp.height;
            if (lp.weight > 0 && height == 0) lp.height = LayoutParams.WRAP_CONTENT;
            measureChild(child, widthSpec, 0, heightSpec, weights > 0 ? 0 : used);
            lp.height = height;
            used += child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;
            width = Math.max(width, child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin);
        }
        int total = resolveSize(Math.max(minHeight, used + paddingTop + paddingBottom), heightSpec);
        int spare = total - used - paddingTop - paddingBottom;
        if (weights > 0 && exact) {
            for (View child : children) {
                LayoutParams lp = lp(child);
                if (child.getVisibility() == GONE || lp.weight <= 0) continue;
                int share = Math.round(spare * lp.weight / weights);
                spare -= share;
                weights -= lp.weight;
                int height = Math.max(0, (lp.height == 0 ? 0 : child.getMeasuredHeight()) + share);
                child.measure(childSpec(widthSpec, paddingLeft + paddingRight + lp.leftMargin + lp.rightMargin, lp.width),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                width = Math.max(width, child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin);
            }
        }
        setMeasuredDimension(resolveSize(Math.max(minWidth, width + paddingLeft + paddingRight), widthSpec), total);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY) return;
        for (View child : children) {
            LayoutParams lp = lp(child);
            if (child.getVisibility() == GONE || lp.width != LayoutParams.MATCH_PARENT) continue;
            child.measure(MeasureSpec.makeMeasureSpec(measuredWidth - paddingLeft - paddingRight - lp.leftMargin - lp.rightMargin,
                    MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(child.getMeasuredHeight(), MeasureSpec.EXACTLY));
        }
    }

    private void measureRow(int widthSpec, int heightSpec) {
        int used = 0;
        float weights = 0;
        boolean exact = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY;
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = lp(child);
            weights += lp.weight;
            if (lp.weight > 0 && lp.width == 0 && exact) {
                used += lp.leftMargin + lp.rightMargin;
                continue;
            }
            int width = lp.width;
            if (lp.weight > 0 && width == 0) lp.width = LayoutParams.WRAP_CONTENT;
            measureChild(child, widthSpec, weights > 0 ? 0 : used, heightSpec, 0);
            lp.width = width;
            used += child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
        }
        int total = resolveSize(Math.max(minWidth, used + paddingLeft + paddingRight), widthSpec);
        int spare = total - used - paddingLeft - paddingRight;
        if (weights > 0 && exact) {
            for (View child : children) {
                LayoutParams lp = lp(child);
                if (child.getVisibility() == GONE || lp.weight <= 0) continue;
                int share = Math.round(spare * lp.weight / weights);
                spare -= share;
                weights -= lp.weight;
                int width = Math.max(0, (lp.width == 0 ? 0 : child.getMeasuredWidth()) + share);
                child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        childSpec(heightSpec, paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin, lp.height));
            }
        }
        int height = 0;
        above = below = 0;
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = lp(child);
            if (lp.height == LayoutParams.MATCH_PARENT && MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY) continue;
            height = Math.max(height, child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
            int baseline = alignsBaselines() ? child.getBaseline() : -1;
            if (baseline < 0) continue;
            above = Math.max(above, baseline + lp.topMargin);
            below = Math.max(below, child.getMeasuredHeight() - baseline + lp.bottomMargin);
        }
        height = Math.max(height, above + below);
        setMeasuredDimension(total, resolveSize(Math.max(minHeight, height + paddingTop + paddingBottom), heightSpec));
        for (View child : children) {
            LayoutParams lp = lp(child);
            if (child.getVisibility() == GONE || lp.height != LayoutParams.MATCH_PARENT) continue;
            child.measure(MeasureSpec.makeMeasureSpec(child.getMeasuredWidth(), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(measuredHeight - paddingTop - paddingBottom - lp.topMargin - lp.bottomMargin,
                            MeasureSpec.EXACTLY));
        }
    }

    // Android lines up a row's texts by their baselines unless the row is centered.
    private boolean alignsBaselines() {
        return (gravity & 0x70) != Gravity.CENTER_VERTICAL;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l - paddingLeft - paddingRight, height = b - t - paddingTop - paddingBottom, used = 0;
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = lp(child);
            used += orientation == VERTICAL ? child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin
                    : child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
        }
        int x = paddingLeft + (orientation == VERTICAL ? 0 : Gravity.x(gravity, width, used));
        int y = paddingTop + (orientation == VERTICAL ? Gravity.y(gravity, height, used) : 0);
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = lp(child);
            int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
            if (orientation == VERTICAL) {
                y += lp.topMargin;
                int at = x + lp.leftMargin + Gravity.x(gravity, width - lp.leftMargin - lp.rightMargin, w);
                child.layout(at, y, at + w, y + h);
                y += h + lp.bottomMargin;
                continue;
            }
            x += lp.leftMargin;
            int at = y + lp.topMargin + Gravity.y(gravity, height - lp.topMargin - lp.bottomMargin, h);
            int baseline = alignsBaselines() && lp.height != LayoutParams.MATCH_PARENT ? child.getBaseline() : -1;
            if (baseline >= 0) {
                at = (gravity & 0x70) == Gravity.BOTTOM ? y + height - below - baseline : y + above - baseline;
            }
            child.layout(x, at, x + w, at + h);
            x += w + lp.rightMargin;
        }
    }
}
