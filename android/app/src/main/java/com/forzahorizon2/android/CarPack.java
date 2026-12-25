package com.forzahorizon2.android;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * A car mod for the Xbox 360 game (Forza Horizon 2 XE, or a pack from tools/car_pack_ff.py), extracted by the player.
 * The launcher only keeps the folder's path (GameOptions.CAR_PACK_FOLDER): the game reads the mod in place and serves
 * its files over its own (app/src/fh2_carros.cpp), so the game folder or the ISO never changes.
 */
final class CarPack {
    private CarPack() {
    }

    /** The chosen folder, or null when none is chosen or it is gone. */
    static File chosen(Context context) {
        String path = GameOptions.get(context, GameOptions.CAR_PACK_FOLDER);
        return !path.isEmpty() && database(new File(path)) != null ? new File(path) : null;
    }

    /** The path of the folder picked with ACTION_OPEN_DOCUMENT_TREE, or null when it has none. */
    static File pathOf(Uri tree) {
        try {
            return GameIso.pathInId(DocumentsContract.buildDocumentUriUsingTree(tree,
                    DocumentsContract.getTreeDocumentId(tree)));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * The mod's car database, or null when the folder is not a car mod. Looked for where the game does (FindMedia in
     * fh2_carros.cpp): the media folder itself, its parent, or one level further up.
     */
    static File database(File folder) {
        if ("media".equalsIgnoreCase(folder.getName())) return databaseIn(folder);
        File media = child(folder, "media");
        if (media != null) return databaseIn(media);
        File[] inside = folder.listFiles();
        if (inside != null) {
            for (File item : inside) {
                media = child(item, "media");
                if (media != null) return databaseIn(media);
            }
        }
        return null;
    }

    /**
     * The mod's database repaired with the game's own (assets/car_pack.sql: prices, names, what is for sale), made
     * again when the mod or the game changes. Null when it cannot be made: the game then uses the mod's as it is.
     */
    static File repairedDatabase(Context context) {
        File folder = chosen(context);
        if (folder == null) return null;
        File mod = database(folder);
        File game = GameIso.gameDataRoot(context);
        File directory = new File(context.getFilesDir(), "car_pack");
        File repaired = new File(directory, "gamedb.slt"), made = new File(directory, "made_from.txt");
        File work = new File(directory, "work.slt"), base = new File(directory, "base.slt");
        try {
            String sql = new String(read(context.getAssets().open("car_pack.sql")), StandardCharsets.UTF_8);
            File gameFile = game.isFile() ? game : new File(game, GAME_DATABASE);
            String from = mod + ":" + mod.length() + ":" + mod.lastModified() + "\n" + gameFile + ":" +
                    gameFile.length() + ":" + gameFile.lastModified() + "\n" + sql.hashCode();
            if (repaired.isFile() && made.isFile() &&
                    from.equals(new String(read(new FileInputStream(made)), StandardCharsets.UTF_8))) {
                return repaired;
            }
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException(directory.getPath());
            Files.copy(mod.toPath(), work.toPath(), StandardCopyOption.REPLACE_EXISTING);
            copyGameDatabase(game, base);
            repair(work, base, sql);
            Files.deleteIfExists(made.toPath());
            Files.move(work.toPath(), repaired.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.write(made.toPath(), from.getBytes(StandardCharsets.UTF_8));
            return repaired;
        } catch (IOException | RuntimeException e) {
            Log.e("fh2", "car pack database", e);
            return null;
        } finally {
            work.delete();
            base.delete();
        }
    }

    private static final String GAME_DATABASE = "media/db/gamedb.slt";

    private static void copyGameDatabase(File game, File target) throws IOException {
        if (!game.isFile()) {
            Files.copy(new File(game, GAME_DATABASE).toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        long[] at = GameIso.find(game, GAME_DATABASE);
        if (at == null) throw new IOException("no " + GAME_DATABASE + " in " + game);
        byte[] bytes = new byte[(int) at[1]];
        try (RandomAccessFile iso = new RandomAccessFile(game, "r"); FileOutputStream out = new FileOutputStream(target)) {
            iso.seek(at[0]);
            iso.readFully(bytes);
            out.write(bytes);
        }
    }

    private static void repair(File database, File base, String sql) {
        // No localized collators: they would add an android_metadata table. No WAL: the game's SQLite is from before it.
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(database.getPath(), null,
                SQLiteDatabase.OPEN_READWRITE | SQLiteDatabase.NO_LOCALIZED_COLLATORS)) {
            try (Cursor mode = db.rawQuery("PRAGMA journal_mode = DELETE", null)) {
                mode.moveToFirst();
            }
            db.execSQL("ATTACH DATABASE ? AS base", new Object[] {base.getPath()});
            StringBuilder statement = new StringBuilder();
            for (String line : sql.split("\n")) {
                if (line.startsWith("--")) continue;
                statement.append(line).append('\n');
                if (!line.endsWith(";")) continue;
                db.execSQL(statement.toString());
                statement.setLength(0);
            }
        }
    }

    private static byte[] read(InputStream input) throws IOException {
        try (InputStream in = input) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    private static File databaseIn(File media) {
        File db = child(media, "db");
        File file = db == null ? null : child(db, "gamedb.slt");
        return file != null && file.length() > 0 ? file : null;
    }

    // Mods come from Windows: any case.
    private static File child(File folder, String name) {
        File[] children = folder.listFiles();
        if (children != null) for (File item : children) if (item.getName().equalsIgnoreCase(name)) return item;
        return null;
    }
}
