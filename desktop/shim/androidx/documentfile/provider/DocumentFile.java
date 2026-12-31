package androidx.documentfile.provider;

import android.content.Context;
import android.net.Uri;

import java.io.File;

public class DocumentFile {
    private final File file;

    private DocumentFile(File file) {
        this.file = file;
    }

    public static DocumentFile fromTreeUri(Context context, Uri tree) { return new DocumentFile(new File(tree.getPath())); }

    public DocumentFile findFile(String name) {
        File child = new File(file, name);
        return child.exists() ? new DocumentFile(child) : null;
    }

    public DocumentFile[] listFiles() {
        File[] files = file.listFiles();
        DocumentFile[] out = new DocumentFile[files == null ? 0 : files.length];
        for (int i = 0; i < out.length; i++) out[i] = new DocumentFile(files[i]);
        return out;
    }

    public String getName() { return file.getName(); }
    public Uri getUri() { return Uri.fromFile(file); }
    public boolean isDirectory() { return file.isDirectory(); }
    public boolean isFile() { return file.isFile(); }
    public long length() { return file.length(); }
    public boolean canRead() { return file.canRead(); }
}
