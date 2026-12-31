package android.content;

import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

import com.forzahorizon2.desktop.Folders;

import java.io.File;

public class Context {
    public static final int MODE_PRIVATE = 0;
    public static final String DISPLAY_SERVICE = "display", VIBRATOR_SERVICE = "vibrator";

    private static final Context APPLICATION = new Context(Resources.getSystem());
    private Resources resources;

    protected Context() {}

    private Context(Resources resources) {
        this.resources = resources;
    }

    public static Context application() { return APPLICATION; }

    protected void attachBaseContext(Context base) { resources = base.resources; }

    public Context getApplicationContext() { return APPLICATION; }
    public Resources getResources() { return resources; }
    public AssetManager getAssets() { return new AssetManager(); }
    public ContentResolver getContentResolver() { return new ContentResolver(); }
    public Context createConfigurationContext(Configuration config) { return new Context(new Resources(config)); }
    public String getString(int id) { return resources.getString(id); }
    public String getString(int id, Object... args) { return resources.getString(id, args); }
    public Drawable getDrawable(int id) { return resources.getDrawable(id); }
    public String getPackageName() { return "com.forzahorizon2.android"; }
    public android.content.pm.PackageManager getPackageManager() { return new android.content.pm.PackageManager(); }
    public int checkSelfPermission(String permission) { return android.content.pm.PackageManager.PERMISSION_GRANTED; }

    public File getFilesDir() { return made(new File(Folders.data(), "files")); }
    public File getCacheDir() { return made(Folders.cache()); }
    public File getExternalFilesDir(String type) { return made(new File(Folders.data(), "downloads")); }

    private static File made(File folder) {
        folder.mkdirs();
        return folder;
    }

    public SharedPreferences getSharedPreferences(String name, int mode) { return SharedPreferences.open(name); }

    public Object getSystemService(String name) {
        return DISPLAY_SERVICE.equals(name) ? new android.hardware.display.DisplayManager()
                : VIBRATOR_SERVICE.equals(name) ? new android.os.Vibrator() : null;
    }

    public <T> T getSystemService(Class<T> type) {
        if (type == android.app.DownloadManager.class) return type.cast(android.app.DownloadManager.get());
        if (type == android.hardware.display.DisplayManager.class) {
            return type.cast(new android.hardware.display.DisplayManager());
        }
        return null;
    }

    public void startActivity(Intent intent) {
        com.forzahorizon2.desktop.Host.start(null, intent, -1);
    }
}
