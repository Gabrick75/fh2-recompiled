package android.os;

/** Swing's event thread is the main thread. */
public final class Looper {
    private static final Looper MAIN = new Looper();

    public static Looper getMainLooper() { return MAIN; }
}
