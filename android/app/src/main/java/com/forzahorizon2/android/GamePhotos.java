package com.forzahorizon2.android;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;

/** The photos saved in the game's photo mode, as JPEGs in Pictures/Forza Horizon 2, where the gallery shows them. */
final class GamePhotos {
    private static final String TAG = "FH2";
    private static final String ALBUM = "Forza Horizon 2";
    private static final int QUALITY = 95;

    private static volatile Context context;

    private GamePhotos() {}

    private static native void nativeStart();

    /** After the game's library is loaded, before the game runs. */
    static void start(Context anyContext) {
        context = anyContext.getApplicationContext();
        nativeStart();
    }

    /** From the native side (android_photos.cpp), on a background thread. The pixels are RGBA, only valid here. */
    @SuppressWarnings("unused")
    private static boolean save(ByteBuffer rgba, int width, int height, String name) {
        Bitmap bitmap = null;
        try {
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.copyPixelsFromBuffer(rgba);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                insert(bitmap, name + ".jpg");
            } else {
                write(bitmap, name + ".jpg");
            }
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Photo not saved to the gallery: " + name, e);
            return false;
        } finally {
            if (bitmap != null) bitmap.recycle();
        }
    }

    private static void insert(Bitmap bitmap, String file) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, file);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM);
        values.put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis());
        values.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri uri = resolver.insert(
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
        if (uri == null) throw new IOException("MediaStore gave no entry");
        boolean done = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                compress(bitmap, out);
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(uri, values, null, null);
            done = true;
        } finally {
            if (!done) resolver.delete(uri, null, null);  // no half photo left pending
        }
    }

    /** Android 8 and 9, with the storage permission the game folder already needs. */
    private static void write(Bitmap bitmap, String file) throws IOException {
        File folder = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create " + folder);
        File target = new File(folder, file);
        try (OutputStream out = new FileOutputStream(target)) {
            compress(bitmap, out);
        }
        MediaScannerConnection.scanFile(context, new String[] {target.getPath()}, new String[] {"image/jpeg"}, null);
    }

    private static void compress(Bitmap bitmap, OutputStream out) throws IOException {
        if (out == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)) {
            throw new IOException("JPEG not written");
        }
    }
}
