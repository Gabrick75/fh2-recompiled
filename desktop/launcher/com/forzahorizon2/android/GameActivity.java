package com.forzahorizon2.android;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;

import com.forzahorizon2.desktop.Folders;
import com.forzahorizon2.desktop.Host;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import static com.forzahorizon2.android.AppLanguage.tr;

/** Runs the game (the fh2 program) with the launcher's options; the launcher is hidden until it closes. */
public class GameActivity extends android.app.Activity {
    private static final int BACKUPS = 10, LOGS = 40;

    @Override
    protected void attachBaseContext(Context base) { super.attachBaseContext(AppLanguage.wrap(base)); }

    @Override
    protected void onCreate(Bundle state) {
        if (!cpuSupported()) {
            stop(tr(R.string.pc_cpu_unsupported));
            return;
        }
        File user = new File(new File(getFilesDir(), "fh2"), "user");
        user.mkdirs();
        backUpSaves(user);
        String log = sessionLog();
        List<String> args = arguments(user, log);
        writeHeader(log, args);
        List<String> command = new ArrayList<>();
        command.add(new File(Folders.install(), "fh2").getPath());
        command.addAll(args);
        // Where the engine keeps what it writes by itself (its settings, the photos): its own folder cannot be written in
        // an AppImage. Not the saves' folder, which is copied before each run.
        File engine = new File(Folders.data(), "engine");
        engine.mkdirs();
        ProcessBuilder builder = new ProcessBuilder(command).directory(engine).inheritIO();
        builder.environment().put("REX_APP_FOLDER", engine.getPath());
        builder.environment().put("LD_LIBRARY_PATH", Folders.install().getAbsolutePath());
        Process game;
        try {
            game = builder.start();
        } catch (IOException e) {
            Log.e("FH2", "the game did not start", e);
            stop(tr(R.string.pc_game_not_started, e.getMessage()));
            return;
        }
        Host.setVisible(false);
        Thread wait = new Thread(() -> {
            int exit;
            try {
                exit = game.waitFor();
            } catch (InterruptedException e) {
                return;
            }
            Log.i("FH2", "the game ended: " + exit);
            Host.post(() -> {
                Host.setVisible(true);
                if (exit == 0) finish();
                else stop(tr(R.string.pc_game_crashed, exit, log));
            });
        }, "game");
        wait.start();
    }

    private void stop(String message) {
        new AlertDialog.Builder(this).setTitle(R_TITLE).setMessage(message).setPositiveButton("OK", null)
                .setOnDismissListener(d -> finish()).show();
    }

    private static final String R_TITLE = "Forza Horizon 2 Recompiled";

    // The game is built for x86-64-v3.
    private static boolean cpuSupported() {
        try {
            for (String line : Files.readAllLines(new File("/proc/cpuinfo").toPath())) {
                if (line.startsWith("flags")) {
                    return Arrays.asList(line.split("\\s+")).containsAll(List.of("avx2", "bmi1", "bmi2", "fma", "f16c", "movbe"));
                }
            }
        } catch (IOException e) {
            Log.w("FH2", "cpuinfo", e);
        }
        return true;
    }

    private List<String> arguments(File user, String log) {
        List<String> args = new ArrayList<>();
        args.add("--game_data_root=" + GameIso.gameDataRoot(this));
        args.add("--fh2_nativo_biblioteca_dir=" + MainActivity.gameRoot().getAbsolutePath());
        args.add("--user_data_root=" + user);
        File cache = getCacheDir();
        args.add("--cache_root=" + cache);
        args.addAll(GameOptions.arguments(this));
        // The phone fills its screen by the view's shape; here the game keeps 16:9 with bars where the screen has another.
        args.removeIf(a -> a.startsWith("--present_letterbox=") || a.startsWith("--fh2_android_")
                || a.startsWith("--render_target_path_vulkan=") || a.startsWith("--vulkan_native_shader_features=")
                || a.startsWith("--vulkan_require_"));
        // Stretched to the whole screen, the game widens its world to the screen's shape (fh2_tela_aspecto).
        String[] extra = getIntent().getStringArrayExtra("fh2.args");
        boolean window = extra != null && Arrays.asList(extra).contains("--fullscreen=false");
        boolean fill = PcOptions.fullscreen(this) && !window && GameOptions.stretch(this);
        java.awt.GraphicsDevice[] monitors = Platform.monitors();
        if (fill && monitors.length > 0) {
            java.awt.DisplayMode mode = monitors[Math.min(PcOptions.monitor(this), monitors.length - 1)].getDisplayMode();
            args.add(String.format(Locale.ROOT, "--fh2_tela_aspecto=%.4f", Math.min(8.0, (double) mode.getWidth() / mode.getHeight())));
        }
        args.add("--present_letterbox=" + !fill);
        PcOptions.arguments(this, args);
        args.add("--log_file=" + log);
        for (String option : extra == null ? new String[0] : extra) {
            int eq = option.indexOf('=');
            String name = eq > 0 ? option.substring(0, eq + 1) : option;
            args.removeIf(a -> a.equals(option) || eq > 0 && a.startsWith(name));
            args.add(option);
        }
        return args;
    }

    private static String sessionLog() {
        File dir = Diagnostics.sessionLogFolder();
        dir.mkdirs();
        prune(dir.listFiles(), LOGS);
        return new File(dir, "fh2_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".log").getPath();
    }

    private static void prune(File[] files, int keep) {
        if (files == null || files.length <= keep) return;
        Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        for (int i = 0; i < files.length - keep; i++) deleteTree(files[i]);
    }

    private void writeHeader(String log, List<String> args) {
        StringBuilder text = new StringBuilder("===== partida ");
        text.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())).append(" =====\n");
        text.append(Diagnostics.summary(this)).append("-- opções do launcher\n");
        for (Map.Entry<String, ?> option : new TreeMap<>(GameOptions.prefs(this).getAll()).entrySet()) {
            text.append(option.getKey()).append(" = ").append(option.getValue()).append('\n');
        }
        text.append("-- argumentos do jogo\n");
        for (String argument : args) text.append(argument).append('\n');
        text.append("=====\n");
        try (FileWriter out = new FileWriter(log, StandardCharsets.UTF_8, true)) {
            out.write(text.toString());
        } catch (IOException e) {
            Log.w("FH2", "session log", e);
        }
    }

    // ---- Saves -----------------------------------------------------------------------------------------------------

    /** A copy of the progress before each run, the newest ten kept, where the import list looks for them. */
    private static void backUpSaves(File user) {
        File[] saves = user.listFiles(File::isDirectory);
        if (saves == null || saves.length == 0) return;
        File root = new File(Environment.getExternalStorageDirectory(), MainActivity.GAME_FOLDER_NAME + "-saves");
        File target = new File(root, new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()));
        try {
            for (File save : saves) copyTree(save, new File(target, save.getName()));
            prune(root.listFiles(), BACKUPS);
        } catch (IOException e) {
            Log.w("FH2", "save backup", e);
        }
    }

    static void copyTree(File source, File target) throws IOException { copyTree(source, target, f -> true); }

    static void copyTree(File source, File target, java.io.FileFilter keep) throws IOException {
        if (!keep.accept(source)) return;
        if (!source.isDirectory()) {
            Files.copy(source.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        if (!target.mkdirs() && !target.isDirectory()) throw new IOException("mkdir " + target);
        File[] children = source.listFiles();
        if (children != null) for (File child : children) copyTree(child, new File(target, child.getName()), keep);
    }

    static void deleteTree(File file) {
        // A link is deleted, never what it points to.
        File[] children = Files.isSymbolicLink(file.toPath()) ? null : file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
