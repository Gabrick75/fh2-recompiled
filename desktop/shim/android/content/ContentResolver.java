package android.content;

import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Only file:// addresses: the desktop's pickers give paths. */
public class ContentResolver {
    private static File file(Uri uri) throws FileNotFoundException {
        if (!"file".equals(uri.getScheme())) throw new FileNotFoundException(uri.toString());
        return new File(uri.getPath());
    }

    public InputStream openInputStream(Uri uri) throws FileNotFoundException { return new FileInputStream(file(uri)); }
    public OutputStream openOutputStream(Uri uri) throws FileNotFoundException { return new FileOutputStream(file(uri)); }
    public OutputStream openOutputStream(Uri uri, String mode) throws FileNotFoundException { return openOutputStream(uri); }

    public ParcelFileDescriptor openFileDescriptor(Uri uri, String mode) throws FileNotFoundException {
        return new ParcelFileDescriptor(new FileInputStream(file(uri)));
    }

    public void takePersistableUriPermission(Uri uri, int flags) {}
}
