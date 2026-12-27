package com.forzahorizon2.android;

import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.IOException;

/**
 * The extracted game, read from the folder where the player has it (GameOptions.GAME_FOLDER), like the disc image
 * (GameIso): nothing is copied. Without a chosen folder, or if it is gone (a removed SD card), it is the app's own
 * folder, MainActivity.gameRoot(), which is also where a folder the app cannot open by path is copied to.
 */
final class GameFolder {
    private GameFolder() {
    }

    static File current(Context context) {
        String path = GameOptions.get(context, GameOptions.GAME_FOLDER);
        if (path.isEmpty()) return MainActivity.gameRoot();
        File folder = new File(path);
        return isGame(folder) ? folder : MainActivity.gameRoot();
    }

    /** Reads the game from this folder from now on, instead of the disc image or another folder. */
    static void use(Context context, File folder) {
        GameOptions.set(context, GameOptions.GAME_FOLDER, same(folder, MainActivity.gameRoot()) ? "" : folder.getAbsolutePath());
        GameOptions.set(context, GameOptions.GAME_ISO, "");
    }

    static boolean isGame(File folder) {
        return new File(folder, "default.xex").isFile() && new File(folder, "media").isDirectory() &&
                new File(folder, "XMediaFacade_default.xex").isFile() &&
                new File(folder, "SpeechFacade_default.xex").isFile();
    }

    /** The game in the picked folder: the folder itself, the one around its media, or one right inside it; or null. */
    static File find(File picked) {
        if (isGame(picked)) return picked;
        File parent = picked.getParentFile();
        if ("media".equalsIgnoreCase(picked.getName()) && parent != null && isGame(parent)) return parent;
        File[] inside = picked.listFiles(File::isDirectory);
        if (inside != null) {
            for (File folder : inside) {
                // Not the app's own half copy (MainActivity.importGameFolder).
                if (!folder.getName().startsWith(".") && isGame(folder)) return folder;
            }
        }
        return null;
    }

    /**
     * The path of the folder picked with ACTION_OPEN_DOCUMENT_TREE if this app can list it by path, or null. When
     * the picker's id spells no path (the Downloads shortcut), from the path of the default.xex in it.
     */
    static File pathOf(Context context, Uri tree) {
        File named = CarPack.pathOf(tree);
        if (named != null && named.listFiles() != null) return named;
        try {
            DocumentFile source = DocumentFile.fromTreeUri(context, tree);
            DocumentFile xex = source != null ? source.findFile("default.xex") : null;
            File file = xex != null ? GameIso.pathOf(context, xex.getUri()) : null;
            File folder = file != null && file.isFile() ? file.getParentFile() : null;
            return folder != null && folder.listFiles() != null ? folder : null;
        } catch (RuntimeException e) {  // the provider refuses or is gone
            return null;
        }
    }

    private static boolean same(File a, File b) {
        try {
            return a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException e) {
            return a.getAbsoluteFile().equals(b.getAbsoluteFile());
        }
    }
}
