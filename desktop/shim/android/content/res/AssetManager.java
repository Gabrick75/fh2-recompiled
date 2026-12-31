package android.content.res;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** The APK's assets, a folder beside the launcher (system property fh2.assets). */
public final class AssetManager {
    private static final File ROOT = new File(System.getProperty("fh2.assets", "assets"));

    public String[] list(String path) throws IOException {
        String[] names = new File(ROOT, path).list();
        if (names == null) return new String[0];
        java.util.Arrays.sort(names);
        return names;
    }

    public InputStream open(String path) throws IOException { return new FileInputStream(new File(ROOT, path)); }
}
