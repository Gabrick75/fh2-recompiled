package android.os;

import com.forzahorizon2.desktop.Folders;

import java.io.File;

public class Environment {
    public static String DIRECTORY_DOCUMENTS = "Documents", DIRECTORY_PICTURES = "Pictures";

    /** Where the launcher keeps what the phone keeps in internal storage: saves exported and backed up. */
    public static File getExternalStorageDirectory() {
        File folder = Folders.data();
        folder.mkdirs();
        return folder;
    }

    public static File getExternalStoragePublicDirectory(String type) {
        return new File(System.getProperty("user.home"), type);
    }

    public static boolean isExternalStorageManager() { return true; }
}
