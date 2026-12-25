package com.forzahorizon2.android;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

/**
 * FH2 Xbox One Lighting, a community mod that comes with the app (assets/xbox_one_lighting, THIRD_PARTY_NOTICES.md): an
 * Anthem folder to copy over the game's media/tracks. The game reads files, not assets, so it is copied to the app's own
 * storage and served from there (app/src/fh2_iluminacao.cpp): the game folder or the ISO never changes.
 */
final class LightingMod {
    private static final String ASSETS = "xbox_one_lighting";

    private LightingMod() {
    }

    /** The folder with the mod's Anthem folder, written again each time (0.3 MB); null when it cannot be. */
    static File folder(Context context) {
        File folder = new File(context.getFilesDir(), "lighting_mod");
        try {
            CarModArchive.delete(folder);
            copy(context.getAssets(), ASSETS, folder);
            return folder;
        } catch (IOException e) {
            Log.e("fh2", "lighting mod", e);
            return null;
        }
    }

    private static void copy(AssetManager assets, String path, File target) throws IOException {
        String[] children = assets.list(path);
        if (children == null || children.length == 0) {
            try (InputStream in = assets.open(path)) {
                Files.copy(in, target.toPath());
            }
            return;
        }
        if (!target.mkdirs()) throw new IOException(target.getPath());
        for (String child : children) copy(assets, path + "/" + child, new File(target, child));
    }
}
