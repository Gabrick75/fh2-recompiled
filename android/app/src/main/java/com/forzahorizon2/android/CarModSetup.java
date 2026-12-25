package com.forzahorizon2.android;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

import static com.forzahorizon2.android.AppLanguage.tr;

/**
 * The car mod from the download to the installed folder (CarModArchive), one at a time. The download is Android's
 * (DownloadManager): it goes on with the app closed, and the launcher picks it up again. The state outlives the
 * activity, which only shows it (MainActivity.showCarPack).
 */
final class CarModSetup {
    enum Stage { IDLE, DOWNLOADING, CHECKING, INSTALLING }

    private static final String ARCHIVE = "car_mod.7z";

    private static volatile Stage stage = Stage.IDLE;
    private static volatile double done;
    private static volatile boolean cancelled;
    private static String error;       // of the last attempt, until the launcher shows it
    private static boolean installed;  // just finished, until the launcher shows it

    private CarModSetup() {
    }

    static File target() {
        File game = MainActivity.gameRoot();
        return new File(new File(game.getParentFile(), game.getName() + "-mods"), "XE-1.2");
    }

    static Stage stage() {
        return stage;
    }

    static int percent() {
        return (int) (done * 100);
    }

    static synchronized String takeError() {
        String text = error;
        error = null;
        return text;
    }

    static synchronized boolean takeInstalled() {
        boolean now = installed;
        installed = false;
        return now;
    }

    private static synchronized void fail(String text) {
        error = text;
    }

    /** Null if there is room to install (and to download first), otherwise what to tell the player. */
    static String roomProblem(boolean download) {
        long needed = CarModArchive.INSTALLED_SIZE + (download ? CarModArchive.SIZE : 0);
        long free = new StatFs(android.os.Environment.getExternalStorageDirectory().getPath()).getAvailableBytes();
        return free >= needed ? null : tr(R.string.car_mod_no_room, gigabytes(needed), gigabytes(free));
    }

    private static String gigabytes(long bytes) {
        return String.format(java.util.Locale.getDefault(), "%.1f", bytes / 1e9);
    }

    static void download(Context context, String url, String userAgent, String cookies) {
        if (stage != Stage.IDLE) return;
        File file = archive(context);
        file.delete();
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url))
                .setTitle(tr(R.string.car_pack)).setDestinationInExternalFilesDir(context, null, ARCHIVE);
        if (userAgent != null) request.addRequestHeader("User-Agent", userAgent);
        if (cookies != null) request.addRequestHeader("Cookie", cookies);
        try {
            long id = context.getSystemService(DownloadManager.class).enqueue(request);
            GameOptions.set(context, GameOptions.CAR_MOD_DOWNLOAD, Long.toString(id));
        } catch (RuntimeException e) {  // the system's download app is disabled
            fail(tr(R.string.car_mod_failed) + e.getMessage());
            return;
        }
        resume(context);
    }

    /** Follows the download that was going on, if any, and installs it when it ends. */
    static synchronized void resume(Context context) {
        String saved = GameOptions.get(context, GameOptions.CAR_MOD_DOWNLOAD);
        if (stage != Stage.IDLE || saved.isEmpty()) return;
        start(Stage.DOWNLOADING, context.getApplicationContext(), app -> {
            long id = Long.parseLong(saved);
            try {
                follow(app, id);
                try (FileInputStream in = new FileInputStream(archive(app))) {
                    install(in);
                }
            } finally {
                // Also when it fails: another try starts from the page, whose links expire.
                GameOptions.set(app, GameOptions.CAR_MOD_DOWNLOAD, "");
                app.getSystemService(DownloadManager.class).remove(id);
                archive(app).delete();
            }
        });
    }

    /** Installs the archive the player already has, wherever the file picker found it. */
    static synchronized void installFrom(Context context, Uri uri) {
        if (stage != Stage.IDLE) return;
        start(Stage.CHECKING, context.getApplicationContext(), app -> {
            try (ParcelFileDescriptor file = app.getContentResolver().openFileDescriptor(uri, "r")) {
                if (file == null) throw new IOException(uri.toString());
                try (FileInputStream in = new FileInputStream(file.getFileDescriptor())) {
                    install(in);
                }
            }
        });
    }

    static void cancel() {
        cancelled = true;
    }

    private interface Work {
        void run(Context context) throws IOException;
    }

    private static final class Cancelled extends IOException {
    }

    private static void start(Stage first, Context app, Work work) {
        stage = first;
        done = 0;
        cancelled = false;
        new Thread(() -> {
            try {
                work.run(app);
                GameOptions.set(app, GameOptions.CAR_PACK_FOLDER, target().getAbsolutePath());
                GameOptions.flag(app, GameOptions.CAR_PACK, true);
                synchronized (CarModSetup.class) {
                    installed = true;
                }
            } catch (Cancelled e) {
                // the player's choice
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.e("fh2", "car mod", e);
                fail(e instanceof Explained ? e.getMessage() : tr(R.string.car_mod_failed) + e.getMessage());
            } finally {
                stage = Stage.IDLE;
            }
        }, "car mod").start();
    }

    /** An error whose text is already for the player. */
    private static final class Explained extends IOException {
        Explained(String text) {
            super(text);
        }
    }

    private static void report(double value) throws IOException {
        done = value;
        if (cancelled) throw new Cancelled();
    }

    private static File archive(Context context) {
        return new File(context.getExternalFilesDir(null), ARCHIVE);
    }

    private static void follow(Context app, long id) throws IOException {
        DownloadManager manager = app.getSystemService(DownloadManager.class);
        while (true) {
            try (Cursor row = manager.query(new DownloadManager.Query().setFilterById(id))) {
                if (row == null || !row.moveToFirst()) throw new Explained(tr(R.string.car_mod_download_failed));
                int status = row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long size = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                long got = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                // A page instead of the file (an expired link), or another file.
                if (size > 0 && size != CarModArchive.SIZE) throw new Explained(tr(R.string.car_mod_wrong_file));
                if (status == DownloadManager.STATUS_FAILED) {
                    throw new Explained(tr(R.string.car_mod_download_failed));
                }
                if (status == DownloadManager.STATUS_SUCCESSFUL) return;
                report((double) got / CarModArchive.SIZE);
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        }
    }

    private static void install(FileInputStream archive) throws IOException {
        done = 0;
        stage = Stage.CHECKING;
        if (!CarModArchive.verify(archive.getChannel(), CarModSetup::report)) {
            throw new Explained(tr(R.string.car_mod_wrong_file));
        }
        String room = roomProblem(false);
        if (room != null) throw new Explained(room);
        done = 0;
        stage = Stage.INSTALLING;
        CarModArchive.install(archive.getChannel(), target(), CarModSetup::report);
    }
}
