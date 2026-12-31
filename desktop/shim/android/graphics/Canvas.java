package android.graphics;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;

/** android.graphics.Canvas over Java2D. The alpha multiplies everything drawn (a fading view and what is in it). */
public class Canvas {
    private Graphics2D g;
    private float alpha = 1f;
    private final ArrayDeque<Object[]> saved = new ArrayDeque<>();

    public Canvas(Graphics2D g) {
        this.g = g;
    }

    public Graphics2D awt() {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        return g;
    }

    /** The graphics, with an extra opacity on top of the canvas's own. */
    public Graphics2D awt(float extra) {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha * extra))));
        return g;
    }

    public void multiplyAlpha(float by) {
        alpha = Math.max(0f, Math.min(1f, alpha * by));
    }

    public boolean isOpaque() { return alpha >= 1f; }

    public int save() {
        saved.push(new Object[] {g, alpha});
        g = (Graphics2D) g.create();
        return saved.size();
    }

    public void restore() {
        g.dispose();
        Object[] was = saved.pop();
        g = (Graphics2D) was[0];
        alpha = (Float) was[1];
    }

    public void translate(float x, float y) {
        g.translate(x, y);
    }

    public void scale(float sx, float sy, float px, float py) {
        g.translate(px, py);
        g.scale(sx, sy);
        g.translate(-px, -py);
    }

    public boolean clipPath(Path path) {
        g.clip(path.awt(null));
        return true;
    }

    public void clipRect(int l, int t, int r, int b) {
        g.clipRect(l, t, r - l, b - t);
    }

    public void drawLine(float x0, float y0, float x1, float y1, Paint paint) {
        stroke(new Line2D.Float(x0, y0, x1, y1), paint);
    }

    public void drawPath(Path path, Paint paint) {
        Shape shape = path.awt(paint.effect);
        if (paint.mask instanceof BlurMaskFilter) {
            glow(path, shape, paint);
        } else if (paint.style == Paint.Style.STROKE) {
            stroke(shape, paint);
        } else {
            source(paint).fill(shape);
        }
    }

    private void stroke(Shape shape, Paint paint) {
        Graphics2D out = source(paint);
        out.setStroke(new BasicStroke(paint.strokeWidth, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        out.draw(shape);
    }

    private Graphics2D source(Paint paint) {
        if (paint.shader instanceof LinearGradient) {
            Graphics2D out = awt((paint.color >>> 24) / 255f);
            out.setPaint(((LinearGradient) paint.shader).awt(paint.filter));
            return out;
        }
        Graphics2D out = awt();
        out.setPaint(new java.awt.Color(ColorFilter.apply(paint.filter, paint.color), true));
        return out;
    }

    private void glow(Path path, Shape shape, Paint paint) {
        if (paint.color >>> 24 == 0) return;
        Paint.Glow glow = paint.glows.get(path);
        if (glow == null || glow.version != path.version || glow.color != paint.color) {
            glow = new Paint.Glow();
            glow.version = path.version;
            glow.color = paint.color;
            Rectangle2D bounds = shape.getBounds2D();
            float sigma = ((BlurMaskFilter) paint.mask).radius * 0.57735f + 0.5f;  // Skia's
            int room = (int) Math.ceil(sigma * 3);
            if (!bounds.isEmpty()) {
                glow.x = (float) Math.floor(bounds.getX()) - room;
                glow.y = (float) Math.floor(bounds.getY()) - room;
                glow.image = blur(shape, glow.x, glow.y, (int) Math.ceil(bounds.getWidth()) + 2 * room + 1,
                        (int) Math.ceil(bounds.getHeight()) + 2 * room + 1, sigma, paint.color);
            }
            paint.glows.put(path, glow);
        }
        if (glow.image != null) {
            Graphics2D out = awt();
            out.translate(glow.x, glow.y);
            out.drawImage(glow.image, 0, 0, null);
            out.translate(-glow.x, -glow.y);
        }
    }

    private static BufferedImage blur(Shape shape, float x, float y, int w, int h, float sigma, int color) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(-x, -y);
        g.setColor(java.awt.Color.WHITE);
        g.fill(shape);
        g.dispose();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        float[] mask = new float[w * h];
        for (int i = 0; i < mask.length; i++) mask[i] = (pixels[i] >>> 24) / 255f;
        // Three box blurs come within a few percent of the gaussian.
        int box = Math.max(1, Math.round((float) Math.sqrt(4 * sigma * sigma + 1)) / 2);
        for (int pass = 0; pass < 3; pass++) {
            mask = lines(mask, w, h, box);
            mask = columns(mask, w, h, box);
        }
        float alpha = color >>> 24;
        for (int i = 0; i < mask.length; i++) pixels[i] = Math.round(alpha * mask[i]) << 24 | color & 0xFFFFFF;
        image.setRGB(0, 0, w, h, pixels, 0, w);
        return image;
    }

    private static float[] lines(float[] in, int w, int h, int r) {
        float[] out = new float[in.length];
        for (int y = 0; y < h; y++) box(in, out, y * w, 1, w, r);
        return out;
    }

    private static float[] columns(float[] in, int w, int h, int r) {
        float[] out = new float[in.length];
        for (int x = 0; x < w; x++) box(in, out, x, w, h, r);
        return out;
    }

    private static void box(float[] in, float[] out, int start, int stride, int n, int r) {
        float sum = 0, by = 1f / (2 * r + 1);
        for (int i = 0; i <= r && i < n; i++) sum += in[start + i * stride];
        for (int i = 0; i < n; i++) {
            out[start + i * stride] = sum * by;
            if (i + r + 1 < n) sum += in[start + (i + r + 1) * stride];
            if (i - r >= 0) sum -= in[start + (i - r) * stride];
        }
    }
}
