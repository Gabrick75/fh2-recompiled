package android.widget;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class FrameLayout extends ViewGroup {
    public static class LayoutParams extends MarginLayoutParams {
        public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;

        public int gravity = Gravity.TOP | Gravity.START;

        public LayoutParams(int width, int height) {
            super(width, height);
        }

        public LayoutParams(int width, int height, int gravity) {
            super(width, height);
            this.gravity = gravity;
        }
    }

    public FrameLayout(Context context) {
        super(context);
    }

    @Override
    protected ViewGroup.LayoutParams defaultParams() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    @Override
    protected ViewGroup.LayoutParams adapt(ViewGroup.LayoutParams params) {
        if (params instanceof LayoutParams) return params;
        LayoutParams mine = new LayoutParams(params.width, params.height);
        mine.copyFrom(params);
        return mine;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = 0, height = 0;
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            measureChild(child, widthSpec, 0, heightSpec, 0);
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            width = Math.max(width, child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin);
            height = Math.max(height, child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin);
        }
        setMeasuredDimension(resolveSize(Math.max(minWidth, width + paddingLeft + paddingRight), widthSpec),
                resolveSize(Math.max(minHeight, height + paddingTop + paddingBottom), heightSpec));
        boolean looseWidth = MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY;
        boolean looseHeight = MeasureSpec.getMode(heightSpec) != MeasureSpec.EXACTLY;
        if (!looseWidth && !looseHeight) return;
        // The children as big as this one, now that its size is known.
        for (View child : children) {
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (child.getVisibility() == GONE || lp.width != -1 && lp.height != -1) continue;
            measureChild(child, lp.width == -1 ? MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY) : widthSpec, 0,
                    lp.height == -1 ? MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY) : heightSpec, 0);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l - paddingLeft - paddingRight, height = b - t - paddingTop - paddingBottom;
        for (View child : children) {
            if (child.getVisibility() == GONE) continue;
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
            int x = paddingLeft + lp.leftMargin + Gravity.x(lp.gravity, width - lp.leftMargin - lp.rightMargin, w);
            int y = paddingTop + lp.topMargin + Gravity.y(lp.gravity, height - lp.topMargin - lp.bottomMargin, h);
            child.layout(x, y, x + w, y + h);
        }
    }
}
