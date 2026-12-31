package android.os;

public class StatFs {
    private final java.io.File path;

    public StatFs(String path) {
        this.path = new java.io.File(path);
    }

    public long getAvailableBytes() { return path.getUsableSpace(); }
}
