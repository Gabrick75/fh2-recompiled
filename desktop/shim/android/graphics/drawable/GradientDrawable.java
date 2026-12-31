package android.graphics.drawable;

import android.graphics.Canvas;
import android.graphics.Rect;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

public class GradientDrawable extends Drawable {
    public static final int RECTANGLE = 0, OVAL = 1;

    public enum Orientation { LEFT_RIGHT, TOP_BOTTOM }

    private Orientation orientation;
    private int[] colors;
    private int color, strokeColor, strokeWidth, shape;
    private float radius;

    public GradientDrawable() {}

    public GradientDrawable(Orientation orientation, int[] colors) {
        this.orientation = orientation;
        this.colors = colors;
    }

    public void setColor(int color) { this.color = color; }
    public void setCornerRadius(float radius) { this.radius = radius; }
    public void setShape(int shape) { this.shape = shape; }

    public void setStroke(int width, int color) {
        strokeWidth = width;
        strokeColor = color;
    }

    /** The filled shape, for clipToOutline. */
    public Shape outline(Rect b, float inset) {
        float w = b.width() - 2 * inset, h = b.height() - 2 * inset;
        if (shape == OVAL) return new Ellipse2D.Float(b.left + inset, b.top + inset, w, h);
        float r = Math.max(0, Math.min(radius - inset, Math.min(w, h) / 2));
        return new RoundRectangle2D.Float(b.left + inset, b.top + inset, w, h, 2 * r, 2 * r);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        Graphics2D g = canvas.awt();
        if (colors != null) {
            boolean across = orientation == Orientation.LEFT_RIGHT;
            float x1 = across ? b.right : b.left, y1 = across ? b.top : b.bottom;
            if (colors.length == 2) {
                g.setPaint(new GradientPaint(b.left, b.top, new Color(colors[0], true), x1, y1,
                        new Color(colors[1], true)));
            } else {
                float[] at = new float[colors.length];
                Color[] stops = new Color[colors.length];
                for (int i = 0; i < at.length; i++) {
                    at[i] = i / (float) (at.length - 1);
                    stops[i] = new Color(colors[i], true);
                }
                g.setPaint(new LinearGradientPaint(b.left, b.top, x1, y1, at, stops));
            }
        } else {
            g.setPaint(new Color(color, true));
        }
        if (colors != null || color >>> 24 != 0) g.fill(outline(b, strokeWidth / 2f));
        if (strokeWidth > 0) {
            g.setPaint(new Color(strokeColor, true));
            g.setStroke(new BasicStroke(strokeWidth));
            g.draw(outline(b, strokeWidth / 2f));
        }
    }
}
