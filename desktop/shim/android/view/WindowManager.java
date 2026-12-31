package android.view;

public class WindowManager {
    public static class LayoutParams {
        public static final int FLAG_KEEP_SCREEN_ON = 128, SOFT_INPUT_STATE_VISIBLE = 4;
        public static final int LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES = 1;

        public int layoutInDisplayCutoutMode;
    }

    public Display getDefaultDisplay() { return new Display(); }
}
