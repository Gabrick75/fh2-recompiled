package android.view;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

import com.forzahorizon2.desktop.Host;

import java.util.ArrayList;
import java.util.List;

public class View {
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8;
    public static final int LAYER_TYPE_NONE = 0, LAYER_TYPE_SOFTWARE = 1;
    public static final int SYSTEM_UI_FLAG_IMMERSIVE_STICKY = 0, SYSTEM_UI_FLAG_HIDE_NAVIGATION = 0,
            SYSTEM_UI_FLAG_FULLSCREEN = 0, SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION = 0,
            SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN = 0;

    public interface OnClickListener { void onClick(View view); }
    public interface OnTouchListener { boolean onTouch(View view, MotionEvent event); }
    public interface OnLayoutChangeListener {
        void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob);
    }

    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0, EXACTLY = 1 << 30, AT_MOST = 2 << 30;

        public static int makeMeasureSpec(int size, int mode) { return Math.max(0, size) | mode; }
        public static int getMode(int spec) { return spec & (3 << 30); }
        public static int getSize(int spec) { return spec & ~(3 << 30); }
    }

    private final Context context;
    protected int left, top, right, bottom, measuredWidth, measuredHeight;
    protected int paddingLeft, paddingTop, paddingRight, paddingBottom, minWidth, minHeight;
    float alpha = 1f, scaleX = 1f, scaleY = 1f, translationX, translationY;
    private int visibility = VISIBLE;
    private boolean enabled = true, pressed, focused, laidOut;
    protected boolean clipToOutline;
    protected Drawable background, foreground;
    private Object tag;
    ViewGroup parent;
    ViewGroup.LayoutParams params;
    private OnClickListener clickListener;
    private OnTouchListener touchListener;
    private final List<OnLayoutChangeListener> layoutListeners = new ArrayList<>();
    private ViewPropertyAnimator animator;

    public View(Context context) {
        this.context = context;
    }

    public final Context getContext() { return context; }

    protected final int dp(float value) {
        return Math.round(value * density());
    }

    protected final float density() {
        return context.getResources().getDisplayMetrics().density;
    }

    // ---- Properties ------------------------------------------------------------------------------------------------

    public void setPadding(int l, int t, int r, int b) {
        paddingLeft = l;
        paddingTop = t;
        paddingRight = r;
        paddingBottom = b;
        requestLayout();
    }

    public void setPaddingRelative(int start, int t, int end, int b) { setPadding(start, t, end, b); }
    public int getPaddingLeft() { return paddingLeft; }
    public int getPaddingTop() { return paddingTop; }
    public int getPaddingRight() { return paddingRight; }
    public int getPaddingBottom() { return paddingBottom; }
    public int getLeft() { return left; }
    public int getTop() { return top; }
    public int getWidth() { return right - left; }
    public int getHeight() { return bottom - top; }
    public int getMeasuredWidth() { return measuredWidth; }
    public int getMeasuredHeight() { return measuredHeight; }
    public float getTranslationX() { return translationX; }
    public float getTranslationY() { return translationY; }
    public ViewParent getParent() { return (ViewParent) parent; }
    public ViewGroup.LayoutParams getLayoutParams() { return params; }

    public void setLayoutParams(ViewGroup.LayoutParams params) {
        this.params = params;
        requestLayout();
    }

    public void setMinimumHeight(int height) { minHeight = height; }
    public void setBackgroundColor(int color) { setBackground(new ColorDrawable(color)); }

    public void setBackground(Drawable drawable) {
        background = drawable;
        invalidate();
    }

    public Drawable getBackground() { return background; }

    public void setForeground(Drawable drawable) {
        foreground = drawable;
        invalidate();
    }

    public void setBackgroundTintList(ColorStateList tint) {}
    public void setElevation(float elevation) {}
    public void setOutlineSpotShadowColor(int color) {}
    public void setOutlineAmbientShadowColor(int color) {}
    public void setLayerType(int type, Paint paint) {}
    public void setContentDescription(CharSequence text) {}
    public void setKeepScreenOn(boolean on) {}
    public void setSystemUiVisibility(int flags) {}
    public void setClipToOutline(boolean clip) { clipToOutline = clip; }
    public boolean performHapticFeedback(int kind) { return false; }
    public void setTag(Object tag) { this.tag = tag; }
    public Object getTag() { return tag; }

    public void setAlpha(float value) {
        alpha = value;
        invalidate();
    }

    public void setTranslationX(float value) {
        translationX = value;
        invalidate();
    }

    public void setTranslationY(float value) {
        translationY = value;
        invalidate();
    }

    public int getVisibility() { return visibility; }

    public void setVisibility(int visibility) {
        if (this.visibility == visibility) return;
        this.visibility = visibility;
        requestLayout();
    }

    public boolean isEnabled() { return enabled; }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) pressed = false;
        stateChanged();
    }

    public boolean isPressed() { return pressed; }

    public void setPressed(boolean pressed) {
        if (this.pressed == pressed) return;
        this.pressed = pressed;
        stateChanged();
    }

    public boolean isFocused() { return focused; }

    /** Keyboard focus (Tab and the arrows), given by Host. */
    public void setFocused(boolean focused) {
        this.focused = focused;
        stateChanged();
    }

    public boolean requestFocus() {
        return false;
    }

    protected void stateChanged() {
        invalidate();
    }

    /** A pressed row presses what is in it too (its background, its switch), as Android's does. */
    protected int[] drawableState() {
        int[] all = new int[4];
        int n = 0;
        if (enabled) all[n++] = android.R.attr.state_enabled;
        if (pressed) all[n++] = android.R.attr.state_pressed;
        if (focused) all[n++] = android.R.attr.state_focused;
        if (isChecked()) all[n++] = android.R.attr.state_checked;
        return java.util.Arrays.copyOf(all, n);
    }

    protected boolean isChecked() { return false; }

    public void setOnClickListener(OnClickListener listener) { clickListener = listener; }
    public void setOnTouchListener(OnTouchListener listener) { touchListener = listener; }
    public void addOnLayoutChangeListener(OnLayoutChangeListener listener) { layoutListeners.add(listener); }

    /** Whether it answers to the pointer: with a click listener, or a control of its own. */
    public boolean isInteractive() { return clickListener != null; }

    public boolean performClick() {
        if (clickListener == null) return false;
        clickListener.onClick(this);
        return true;
    }

    /** From Host, in the view's own coordinates. The listener only looks: it never takes the touch. */
    public void pointer(int action, float x, float y) {
        if (touchListener != null) touchListener.onTouch(this, new MotionEvent(action));
    }

    /** Whether a vertical drag over it scrolls the page (false for the controls that are dragged). */
    public boolean letsPageScroll() { return true; }

    public ViewPropertyAnimator animate() {
        if (animator == null) animator = new ViewPropertyAnimator(this);
        return animator;
    }

    public boolean post(Runnable action) {
        Host.post(() -> {
            Host.layoutNow();
            action.run();
        });
        return true;
    }

    public View findViewWithTag(Object tag) {
        return tag.equals(this.tag) ? this : null;
    }

    public View getRootView() {
        View root = this;
        while (root.parent != null) root = root.parent;
        return root;
    }

    /** Where the view's corner is in the window. */
    public float[] locationInWindow() {
        float x = 0, y = 0;
        for (View v = this; v != null; v = v.parent) {
            x += v.left + v.translationX;
            y += v.top + v.translationY;
            if (v.parent != null) y -= v.parent.scrollOffset();
        }
        return new float[] {x, y};
    }

    /** Attached to what is on screen, and nothing around it is hidden. */
    public boolean isShown() {
        for (View v = this; v != null; v = v.parent) if (v.visibility != VISIBLE) return false;
        return Host.isRoot(getRootView());
    }

    // ---- Layout ----------------------------------------------------------------------------------------------------

    public void requestLayout() { Host.requestLayout(); }
    public void invalidate() { Host.invalidate(); }

    public final void measure(int widthSpec, int heightSpec) {
        onMeasure(widthSpec, heightSpec);
    }

    protected void onMeasure(int widthSpec, int heightSpec) {
        // A plain View takes the room it is offered, as Android's does.
        setMeasuredDimension(MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED ? minWidth
                : MeasureSpec.getSize(widthSpec), MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? minHeight
                : MeasureSpec.getSize(heightSpec));
    }

    protected final void setMeasuredDimension(int width, int height) {
        measuredWidth = width;
        measuredHeight = height;
    }

    protected static int resolveSize(int wanted, int spec) {
        int size = MeasureSpec.getSize(spec);
        switch (MeasureSpec.getMode(spec)) {
            case MeasureSpec.EXACTLY: return size;
            case MeasureSpec.AT_MOST: return Math.min(wanted, size);
            default: return wanted;
        }
    }

    /** From the top to the text's baseline, or -1. */
    public int getBaseline() { return -1; }

    public final void layout(int l, int t, int r, int b) {
        int ol = left, ot = top, or = right, ob = bottom;
        boolean changed = !laidOut || l != ol || t != ot || r != or || b != ob;
        laidOut = true;
        left = l;
        top = t;
        right = r;
        bottom = b;
        onLayout(changed, l, t, r, b);
        for (OnLayoutChangeListener listener : new ArrayList<>(layoutListeners)) {
            listener.onLayoutChange(this, l, t, r, b, ol, ot, or, ob);
        }
    }

    protected void onLayout(boolean changed, int l, int t, int r, int b) {}

    // ---- Drawing ---------------------------------------------------------------------------------------------------

    public final void draw(Canvas canvas) {
        if (visibility != VISIBLE || alpha <= 0f) return;
        int w = getWidth(), h = getHeight();
        canvas.save();
        canvas.translate(left + translationX, top + translationY);
        if (scaleX != 1f || scaleY != 1f) canvas.scale(scaleX, scaleY, w / 2f, h / 2f);
        canvas.multiplyAlpha(alpha);
        paint(background, canvas, w, h);
        boolean clip = clipToOutline && clipsChildren() && background instanceof GradientDrawable;
        if (clip) {
            canvas.save();
            canvas.awt().clip(((GradientDrawable) background).outline(new Rect(0, 0, w, h), 0));
        }
        onDraw(canvas);
        dispatchDraw(canvas);
        if (clip) canvas.restore();
        paint(foreground, canvas, w, h);
        if (focused && !drawsOwnFocus()) {
            java.awt.Graphics2D g = canvas.awt(0.9f);
            g.setColor(java.awt.Color.WHITE);
            g.setStroke(new java.awt.BasicStroke(dp(1.5f)));
            int in = dp(2), round = dp(16);
            g.drawRoundRect(in, in, w - 2 * in - 1, h - 2 * in - 1, round, round);
        }
        canvas.restore();
    }

    protected boolean clipsChildren() { return true; }

    protected boolean drawsOwnFocus() {
        return background != null && background.isStateful()
                && !(background instanceof android.graphics.drawable.StateListDrawable);
    }

    private void paint(Drawable drawable, Canvas canvas, int w, int h) {
        if (drawable == null) return;
        drawable.setBounds(0, 0, w, h);
        if (drawable.isStateful()) drawable.setState(drawableState());
        drawable.draw(canvas);
    }

    protected void onDraw(Canvas canvas) {}
    protected void dispatchDraw(Canvas canvas) {}
}
