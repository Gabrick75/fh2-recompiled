package android.view;

public class Gravity {
    public static final int TOP = 0x30, BOTTOM = 0x50, CENTER_VERTICAL = 0x10, FILL_VERTICAL = 0x70;
    public static final int LEFT = 0x03, RIGHT = 0x05, CENTER_HORIZONTAL = 0x01, FILL_HORIZONTAL = 0x07;
    public static final int START = 0x00800003, END = 0x00800005, CENTER = 0x11, FILL = 0x77;
    public static final int NO_GRAVITY = 0;

    /** Where a child of this size starts in the room, from the gravity's horizontal part. */
    public static int x(int gravity, int room, int size) {
        int h = gravity & 0x07;
        return h == RIGHT ? room - size : h == CENTER_HORIZONTAL ? (room - size) / 2 : 0;
    }

    public static int y(int gravity, int room, int size) {
        int v = gravity & 0x70;
        return v == BOTTOM ? room - size : v == CENTER_VERTICAL ? (room - size) / 2 : 0;
    }
}
