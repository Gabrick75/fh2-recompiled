package android.view;

import android.content.Context;
import android.graphics.Canvas;

import java.awt.image.BufferedImage;

/** Shows the last video frame given to it, filling the view: what does not fit is cropped evenly. */
public class TextureView extends View {
    private volatile BufferedImage frame;

    public TextureView(Context context) {
        super(context);
    }

    public void setFrame(BufferedImage frame) {
        boolean first = this.frame == null || frame == null;
        this.frame = frame;
        if (first) com.forzahorizon2.desktop.Host.invalidate();
        else com.forzahorizon2.desktop.Host.videoFrame();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (frame == null) return;
        if (com.forzahorizon2.desktop.Host.videoHole(this, canvas)) return;
        drawFrame(canvas);
    }

    public void drawFrame(Canvas canvas) {
        BufferedImage image = frame;
        if (image == null) return;
        float scale = Math.max(getWidth() / (float) image.getWidth(), getHeight() / (float) image.getHeight());
        int w = Math.round(image.getWidth() * scale), h = Math.round(image.getHeight() * scale);
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), getHeight());
        canvas.awt().drawImage(image, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
        canvas.restore();
    }
}
