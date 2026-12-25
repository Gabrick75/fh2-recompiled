package com.forzahorizon2.android;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * FH2 Xbox One Lighting, or another version of it: a .zip with an Anthem folder (a few small files) that its author has
 * the player copy over the game's media/tracks. It is kept in the app's own storage and the game reads it from there
 * (app/src/fh2_iluminacao.cpp): the game folder or the ISO never changes.
 */
final class LightingMod {
    private static final long MAX_SIZE = 64L << 20;  // the mod has 0.3 MB; the open world's folder has gigabytes

    private LightingMod() {
    }

    /** The folder with the mod's Anthem folder, or null when it is not installed. */
    static File installed(Context context) {
        File folder = folder(context);
        return new File(folder, "Anthem").isDirectory() ? folder : null;
    }

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "lighting_mod");
    }

    /** Replaces the installed one, only once the whole .zip was read. False when it is not a lighting mod. */
    static boolean install(Context context, Uri zip) throws IOException {
        File folder = folder(context);
        File staging = new File(context.getFilesDir(), "lighting_mod.installing");
        CarModArchive.delete(staging);
        boolean lighting = false;
        long total = 0;
        try (InputStream raw = context.getContentResolver().openInputStream(zip)) {
            if (raw == null) throw new IOException(zip.toString());
            ZipInputStream input = new ZipInputStream(raw);
            byte[] buffer = new byte[1 << 16];
            for (ZipEntry entry; (entry = input.getNextEntry()) != null; ) {
                String path = anthemPath(entry);
                if (path == null) continue;
                File file = new File(new File(staging, "Anthem"), path);
                File parent = file.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException(parent.getPath());
                try (OutputStream out = new FileOutputStream(file)) {
                    for (int count; (count = input.read(buffer)) > 0; ) {
                        total += count;
                        if (total > MAX_SIZE) return false;
                        out.write(buffer, 0, count);
                    }
                }
                String name = file.getName().toLowerCase(Locale.ROOT);
                lighting |= name.startsWith("timeofday") || name.equals("tracksettings.xml");
            }
            if (!lighting) return false;
            CarModArchive.delete(folder);
            if (!staging.renameTo(folder)) throw new IOException(folder.getPath());
            return true;
        } catch (IllegalArgumentException e) {  // a name in the .zip that is not UTF-8
            return false;
        } finally {
            CarModArchive.delete(staging);
        }
    }

    /** The path inside the Anthem folder, wherever that is in the .zip; null for anything else (a read-me). */
    private static String anthemPath(ZipEntry entry) {
        String path = "/" + entry.getName().replace('\\', '/');
        int anthem = path.toLowerCase(Locale.ROOT).indexOf("/anthem/");
        if (entry.isDirectory() || anthem < 0 || path.contains("/../")) return null;
        path = path.substring(anthem + "/anthem/".length());
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".xml") || lower.endsWith(".dds") ? path : null;
    }
}
