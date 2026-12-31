package android.view;

import android.graphics.drawable.Drawable;

/** A dialog's window, or the launcher's own (which only has its root view). */
public class Window {
    public Drawable background;
    public boolean backgroundSet;
    public int width = ViewGroup.LayoutParams.WRAP_CONTENT, height = ViewGroup.LayoutParams.WRAP_CONTENT;
    private final WindowManager.LayoutParams attributes = new WindowManager.LayoutParams();
    private final View decor;

    public Window(View decor) {
        this.decor = decor;
    }

    public View getDecorView() { return decor; }
    public WindowManager.LayoutParams getAttributes() { return attributes; }
    public void setAttributes(WindowManager.LayoutParams attributes) {}
    public void addFlags(int flags) {}
    public void clearFlags(int flags) {}
    public void setSoftInputMode(int mode) {}

    public void setBackgroundDrawable(Drawable drawable) {
        background = drawable;
        backgroundSet = true;
    }

    public void setLayout(int width, int height) {
        this.width = width;
        this.height = height;
        com.forzahorizon2.desktop.Host.requestLayout();
    }
}
