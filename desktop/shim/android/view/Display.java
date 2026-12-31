package android.view;

import android.util.DisplayMetrics;

import java.awt.GraphicsEnvironment;

public final class Display {
    public static final int DEFAULT_DISPLAY = 0;

    /** HDR output is the phone's: a computer's says it has none. */
    public static final class HdrCapabilities {
        public static final int HDR_TYPE_HDR10 = 2, HDR_TYPE_HDR10_PLUS = 4, HDR_TYPE_HLG = 3, HDR_TYPE_DOLBY_VISION = 1;

        public int[] getSupportedHdrTypes() { return new int[0]; }
        public float getDesiredMaxLuminance() { return 0; }
        public float getDesiredMaxAverageLuminance() { return 0; }
        public float getDesiredMinLuminance() { return 0; }
    }

    public HdrCapabilities getHdrCapabilities() { return new HdrCapabilities(); }
    public boolean isHdrSdrRatioAvailable() { return false; }
    public float getHdrSdrRatio() { return 1; }

    public void getRealMetrics(DisplayMetrics out) {
        java.awt.DisplayMode mode = GraphicsEnvironment.isHeadless() ? new java.awt.DisplayMode(1920, 1080, 32, 60)
                : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDisplayMode();
        out.widthPixels = mode.getWidth();
        out.heightPixels = mode.getHeight();
        out.density = 1;
    }
}
