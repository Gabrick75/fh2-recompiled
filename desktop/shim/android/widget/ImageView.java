package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ImageDrawable;
import android.view.View;

import java.awt.Graphics2D;
import java.awt.TexturePaint;
import java.awt.image.BufferedImage;

public class ImageView extends View {
    public enum ScaleType { FIT_CENTER, CENTER, CENTER_CROP }

    private ImageDrawable image;
    private ScaleType scale = ScaleType.FIT_CENTER;
    private ColorStateList tint;
    private int imageAlpha = 255;
    private BufferedImage cropped;  // the clipped image at its drawn size

    public ImageView(Context context) {
        super(context);
    }

    public void setImageResource(int id) { setImage((ImageDrawable) getContext().getDrawable(id)); }

    public void setImageBitmap(Bitmap bitmap) {
        setImage(bitmap == null ? null : new ImageDrawable.Image(bitmap.awt));
    }

    private void setImage(ImageDrawable drawable) {
        image = drawable;
        cropped = null;
        requestLayout();
    }

    public void setScaleType(ScaleType type) { scale = type; }
    public void setImageAlpha(int alpha) { imageAlpha = alpha; }

    public void setImageTintList(ColorStateList tint) {
        this.tint = tint;
        invalidate();
    }

    public void setColorFilter(ColorFilter filter) {
        if (!(image instanceof ImageDrawable.Image) || !(filter instanceof ColorMatrixColorFilter)) return;
        BufferedImage from = ((ImageDrawable.Image) image).image;
        BufferedImage to = new BufferedImage(from.getWidth(), from.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < to.getHeight(); y++) {
            for (int x = 0; x < to.getWidth(); x++) to.setRGB(x, y, ((ColorMatrixColorFilter) filter).apply(from.getRGB(x, y)));
        }
        setImage(new ImageDrawable.Image(to));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = image == null ? 0 : image.getIntrinsicWidth(), h = image == null ? 0 : image.getIntrinsicHeight();
        setMeasuredDimension(resolveSize(Math.max(minWidth, w + paddingLeft + paddingRight), widthSpec),
                resolveSize(Math.max(minHeight, h + paddingTop + paddingBottom), heightSpec));
    }

    @Override
    protected boolean clipsChildren() { return false; }  // onDraw clips the image itself, with a smooth edge

    @Override
    protected void onDraw(Canvas canvas) {
        if (image == null) return;
        float w = getWidth() - paddingLeft - paddingRight, h = getHeight() - paddingTop - paddingBottom;
        float iw = image.getIntrinsicWidth(), ih = image.getIntrinsicHeight();
        float by = scale == ScaleType.CENTER ? 1 : scale == ScaleType.CENTER_CROP ? Math.max(w / iw, h / ih)
                : Math.min(w / iw, h / ih);
        int dw = Math.round(iw * by), dh = Math.round(ih * by);
        int x = paddingLeft + Math.round((w - dw) / 2), y = paddingTop + Math.round((h - dh) / 2);
        image.setTint(tint == null ? null : tint.getColorForState(drawableState(), 0xFFFFFFFF));
        canvas.save();
        canvas.multiplyAlpha(imageAlpha / 255f);
        Drawable shape = background;
        if (clipToOutline && shape instanceof GradientDrawable) {
            if (cropped == null || cropped.getWidth() != getWidth() || cropped.getHeight() != getHeight()) {
                cropped = shrink(x, y, dw, dh);
            }
            Graphics2D g = canvas.awt();
            g.setPaint(new TexturePaint(cropped, new java.awt.Rectangle(0, 0, getWidth(), getHeight())));
            g.fill(((GradientDrawable) shape).outline(new Rect(0, 0, getWidth(), getHeight()), 0));
        } else {
            image.setBounds(x, y, x + dw, y + dh);
            image.draw(canvas);
        }
        canvas.restore();
    }

    private BufferedImage shrink(int x, int y, int w, int h) {
        // Halved step by step: one big step down would leave jagged edges.
        BufferedImage source = ((ImageDrawable.Image) image).image;
        while (source.getWidth() > 2 * w && source.getHeight() > 2 * h) {
            source = scaled(source, 0, 0, source.getWidth() / 2, source.getHeight() / 2, source.getWidth() / 2,
                    source.getHeight() / 2);
        }
        return scaled(source, x, y, w, h, getWidth(), getHeight());
    }

    private static BufferedImage scaled(BufferedImage from, int x, int y, int w, int h, int width, int height) {
        BufferedImage to = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = to.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(from, x, y, w, h, null);
        g.dispose();
        return to;
    }
}
