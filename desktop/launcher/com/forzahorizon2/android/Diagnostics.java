package com.forzahorizon2.android;

import android.content.Context;
import android.os.Environment;

import com.forzahorizon2.desktop.Folders;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.json.JSONArray;
import org.json.JSONObject;

/** The GPU's test and the report to send, a computer's version. */
final class Diagnostics {
    private static final int LIMIT = 4 << 20;  // of each log

    private static JSONArray gpus;

    private Diagnostics() {
    }

    /** Every Vulkan GPU, from fh2_gpu_probe: a program apart, so a driver that crashes takes only it. */
    static synchronized JSONArray gpus() {
        if (gpus != null) return gpus;
        gpus = new JSONArray();
        try {
            Process probe = new ProcessBuilder(new File(Folders.install(), "fh2_gpu_probe").getPath())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            byte[][] out = {new byte[0]};
            Thread reader = new Thread(() -> {
                try {
                    out[0] = probe.getInputStream().readAllBytes();
                } catch (IOException e) {
                    // what was read so far is not a whole answer
                }
            });
            reader.start();
            if (!probe.waitFor(10, TimeUnit.SECONDS)) probe.destroyForcibly();
            reader.join(1000);
            gpus = new JSONArray(new String(out[0], StandardCharsets.UTF_8));
        } catch (Exception e) {
            android.util.Log.w("FH2", "GPU test", e);
        }
        return gpus;
    }

    /** The chosen GPU, or the first real one: a software renderer only when there is nothing else. */
    static JSONObject gpu() {
        JSONArray all = gpus();
        int chosen = PcOptions.gpu(Context.application());
        JSONObject first = null;
        for (int i = 0; i < all.length(); i++) {
            JSONObject gpu = all.optJSONObject(i);
            if (gpu.optInt("index") == chosen) return gpu;
            if (first == null || software(first) && !software(gpu)) first = gpu;
        }
        return first != null ? first : new JSONObject().put("probeError", "no Vulkan GPU");
    }

    static boolean software(JSONObject gpu) { return gpu.optInt("deviceType") == 4; }  // VK_PHYSICAL_DEVICE_TYPE_CPU

    static String summary(Context context) {
        JSONObject gpu = gpu();
        GameEdition edition = GameEdition.of(context, MainActivity.gameRoot());
        return "FH2 Recompiled " + BuildConfig.VERSION_NAME + " (commit " + BuildConfig.GIT_COMMIT + " de " + BuildConfig.GIT_DATE
                + ")\nPC: " + system() + "\nGPU: " + gpu.optString("gpu", "indisponível") + "\nVulkan: "
                + gpu.optString("vulkan", "indisponível") + "\nEdição do jogo: " + (edition == null ? "sem default.xex"
                : edition.supported() ? GameEdition.SUPPORTED_NAME : "incompatível") + "\n";
    }

    private static String system() {
        String name = System.getProperty("os.name") + " " + System.getProperty("os.version"), cpu = "";
        try {
            for (String line : Files.readAllLines(new File("/etc/os-release").toPath())) {
                if (line.startsWith("PRETTY_NAME=")) name = line.substring(12).replace("\"", "") + ", " + name;
            }
            for (String line : Files.readAllLines(new File("/proc/cpuinfo").toPath())) {
                if (line.startsWith("model name")) cpu = ", " + line.substring(line.indexOf(':') + 1).trim();
            }
        } catch (IOException e) {
            // the name alone
        }
        return name + cpu + ", " + System.getenv("XDG_CURRENT_DESKTOP") + " " + System.getenv("XDG_SESSION_TYPE");
    }

    static void recordLaunch(Context context) {}

    static File sessionLogFolder() { return Folders.logs(); }

    static File createReport(Context context, String description, boolean root) throws Exception {
        File report = new File(context.getCacheDir(), "FH2-diagnostico.zip");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(report))) {
            add(zip, "resumo.txt", (summary(context) + "\n" + gpus().toString(2) + "\n").getBytes(StandardCharsets.UTF_8));
            add(zip, "opcoes.txt", GameOptions.prefs(context).getAll().toString().getBytes(StandardCharsets.UTF_8));
            if (description != null) add(zip, "problema.txt", description.getBytes(StandardCharsets.UTF_8));
            File[] logs = sessionLogFolder().listFiles((dir, name) -> name.endsWith(".log"));
            if (logs == null) logs = new File[0];
            Arrays.sort(logs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = 0; i < Math.min(4, logs.length); i++) add(zip, "logs/" + logs[i].getName(), ends(logs[i]));
        }
        return report;
    }

    private static void add(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    // The start (settings, GPU) and the end (what went wrong) of a long log.
    private static byte[] ends(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long size = in.length();
            byte[] data = new byte[(int) Math.min(size, LIMIT)];
            if (size <= LIMIT) {
                in.readFully(data);
                return data;
            }
            in.readFully(data, 0, LIMIT / 4);
            in.seek(size - LIMIT * 3L / 4);
            in.readFully(data, LIMIT / 4, LIMIT * 3 / 4);
            return data;
        }
    }
}
