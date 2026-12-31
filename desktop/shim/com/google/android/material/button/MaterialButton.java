package com.google.android.material.button;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.ImageDrawable;
import android.view.Gravity;
import android.widget.TextView;

public class MaterialButton extends TextView {
    public static final int ICON_GRAVITY_TEXT_START = 2;

    private ImageDrawable icon;
    private int iconSize, iconPadding;
    private ColorStateList iconTint;

    public MaterialButton(Context context) {
        super(context);
        setGravity(Gravity.CENTER);
        setPadding(dp(24), 0, dp(24), 0);
        minWidth = dp(88);
        minHeight = dp(48);
    }

    public void setIcon(Drawable icon) {
        this.icon = (ImageDrawable) icon;
        requestLayout();
    }

    public void setIconSize(int size) { iconSize = size; }
    public void setIconPadding(int padding) { iconPadding = padding; }
    public void setIconGravity(int gravity) {}
    public void setIconTint(ColorStateList tint) { iconTint = tint; }
    public void setInsetTop(int inset) {}
    public void setInsetBottom(int inset) {}
    public void setMinWidth(int width) { minWidth = width; }
    public void setMinHeight(int height) { minHeight = height; }

    @Override
    protected int extraWidth() { return icon == null ? 0 : iconSize + iconPadding; }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (icon == null) return;
        int room = getWidth() - paddingLeft - paddingRight - extraWidth();
        int x = paddingLeft + (room - textWidth(room)) / 2, y = (getHeight() - iconSize) / 2;
        if (iconTint != null) icon.setTint(iconTint.getColorForState(drawableState(), 0xFFFFFFFF));
        icon.setBounds(x, y, x + iconSize, y + iconSize);
        icon.draw(canvas);
    }
}
