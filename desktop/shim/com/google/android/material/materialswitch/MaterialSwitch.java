package com.google.android.material.materialswitch;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.view.View;
import android.widget.CompoundButton;

import com.forzahorizon2.desktop.Host;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/** Material 3's switch: a 52x32 track and a thumb that grows from 16 to 24 as it turns on (28 while held). */
public class MaterialSwitch extends View {
    private boolean checked;
    private float at, held;  // 0 off, 1 on; and how much the thumb is held
    private boolean moving;
    private ColorStateList thumb, track;
    private CompoundButton.OnCheckedChangeListener listener;

    public MaterialSwitch(Context context) {
        super(context);
    }

    public void setThumbTintList(ColorStateList tint) { thumb = tint; }
    public void setTrackTintList(ColorStateList tint) { track = tint; }
    public void setTrackDecorationTintList(ColorStateList tint) {}
    public void setOnCheckedChangeListener(CompoundButton.OnCheckedChangeListener listener) { this.listener = listener; }

    public void setChecked(boolean on) {
        if (checked == on) return;
        checked = on;
        if (isShown()) move();
        else at = on ? 1 : 0;
        invalidate();
        if (listener != null) listener.onCheckedChanged(this, on);
    }

    public void toggle() { setChecked(!checked); }

    @Override
    protected boolean isChecked() { return checked; }

    @Override
    public boolean isInteractive() { return true; }

    @Override
    public boolean performClick() {
        toggle();
        return true;
    }

    @Override
    protected void stateChanged() {
        super.stateChanged();
        move();
    }

    private void move() {
        if (moving) return;
        moving = true;
        long[] last = {System.nanoTime()};
        Host.animate((now, finished) -> {
            float step = (now - last[0]) / 1e6f / 160f;
            last[0] = now;
            float to = checked ? 1 : 0, hold = isPressed() ? 1 : 0;
            at = towards(at, to, step);
            held = towards(held, hold, step);
            invalidate();
            if (at == to && held == hold) {
                moving = false;
                finished.run();
            }
        });
    }

    private static float towards(float from, float to, float step) {
        return from < to ? Math.min(to, from + step) : Math.max(to, from - step);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(dp(52), widthSpec), resolveSize(dp(48), heightSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = density(), w = 52 * d, h = 32 * d, y = (getHeight() - h) / 2, eased = at * at * (3 - 2 * at);
        int[] on = {android.R.attr.state_enabled, android.R.attr.state_checked}, off = {android.R.attr.state_enabled};
        Graphics2D g = canvas.awt();
        g.setColor(mix(track.getColorForState(off, 0), track.getColorForState(on, 0), eased));
        g.fill(new RoundRectangle2D.Float(0, y, w, h, h, h));
        float size = (16 + 8 * eased) * (1 - held) + 28 * held;
        float x = (16 + 20 * eased) * d;
        g.setColor(mix(thumb.getColorForState(off, 0), thumb.getColorForState(on, 0), eased));
        g.fill(new Ellipse2D.Float(x - size * d / 2, y + h / 2 - size * d / 2, size * d, size * d));
    }

    private static Color mix(int from, int to, float at) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            out |= Math.round(a + (b - a) * at) << shift;
        }
        return new Color(out, true);
    }
}
