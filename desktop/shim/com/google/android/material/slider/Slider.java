package com.google.android.material.slider;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

public class Slider extends View {
    public interface OnChangeListener { void onValueChange(Slider slider, float value, boolean fromUser); }

    public interface OnSliderTouchListener {
        void onStartTrackingTouch(Slider slider);
        void onStopTrackingTouch(Slider slider);
    }

    private static final int SIDE = 16, THUMB = 10, HALO = 24;  // dp

    private float from, to = 1, step, value;
    private int trackHeight;
    private ColorStateList active, inactive, thumb, halo;
    private boolean dragging;
    private final List<OnChangeListener> changes = new ArrayList<>();
    private final List<OnSliderTouchListener> touches = new ArrayList<>();

    public Slider(Context context) {
        super(context);
        trackHeight = dp(4);
    }

    public void setValueFrom(float value) { from = value; }
    public void setValueTo(float value) { to = value; }
    public void setStepSize(float step) { this.step = step; }
    public float getValue() { return value; }
    public void setValue(float value) { change(value, false); }
    public void setLabelBehavior(int behavior) {}
    public void setTickVisible(boolean visible) {}
    public void setThumbElevation(float elevation) {}
    public void setTrackHeight(int height) { trackHeight = height; }
    public void setTrackActiveTintList(ColorStateList tint) { active = tint; }
    public void setTrackInactiveTintList(ColorStateList tint) { inactive = tint; }
    public void setThumbTintList(ColorStateList tint) { thumb = tint; }
    public void setHaloTintList(ColorStateList tint) { halo = tint; }
    public void addOnChangeListener(OnChangeListener listener) { changes.add(listener); }
    public void addOnSliderTouchListener(OnSliderTouchListener listener) { touches.add(listener); }

    private void change(float wanted, boolean user) {
        float next = Math.max(from, Math.min(to, wanted));
        if (step > 0) next = Math.min(to, from + Math.round((next - from) / step) * step);
        if (next == value) return;
        value = next;
        invalidate();
        for (OnChangeListener listener : changes) listener.onValueChange(this, value, user);
    }

    /** The keyboard's arrows. */
    public void nudge(int direction) {
        change(value + direction * (step > 0 ? step : (to - from) / 20), true);
        for (OnSliderTouchListener listener : touches) listener.onStopTrackingTouch(this);
    }

    @Override public boolean isInteractive() { return true; }
    @Override public boolean letsPageScroll() { return !dragging; }

    @Override
    public void pointer(int action, float x, float y) {
        if (!isEnabled()) return;
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = true;
            for (OnSliderTouchListener listener : touches) listener.onStartTrackingTouch(this);
        }
        if (dragging && action != MotionEvent.ACTION_CANCEL) {
            float side = dp(SIDE);
            change(from + (x - side) / Math.max(1, getWidth() - 2 * side) * (to - from), true);
        }
        if (dragging && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            dragging = false;
            for (OnSliderTouchListener listener : touches) listener.onStopTrackingTouch(this);
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(dp(200), widthSpec), resolveSize(dp(48), heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int[] state = drawableState();
        float side = dp(SIDE), width = getWidth() - 2 * side, middle = getHeight() / 2f, round = trackHeight;
        float x = side + width * (to > from ? (value - from) / (to - from) : 0);
        Graphics2D g = canvas.awt();
        g.setColor(new Color(inactive.getColorForState(state, 0), true));
        g.fill(new RoundRectangle2D.Float(side - round / 2, middle - round / 2, width + round, round, round, round));
        g.setColor(new Color(active.getColorForState(state, 0), true));
        g.fill(new RoundRectangle2D.Float(side - round / 2, middle - round / 2, x - side + round, round, round, round));
        if (dragging) {
            g.setColor(new Color(halo.getColorForState(state, 0), true));
            circle(g, x, middle, dp(HALO));
        }
        g.setColor(new Color(0x40000000, true));  // the thumb's little shadow
        circle(g, x, middle + dp(1), dp(THUMB) + dp(0.6f));
        g.setColor(new Color(thumb.getColorForState(state, 0), true));
        circle(g, x, middle, dp(THUMB));
    }

    private static void circle(Graphics2D g, float x, float y, float radius) {
        g.fill(new Ellipse2D.Float(x - radius, y - radius, 2 * radius, 2 * radius));
    }
}
