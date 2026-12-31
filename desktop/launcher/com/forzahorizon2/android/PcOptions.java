package com.forzahorizon2.android;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/** The options only a computer has: the window, the monitor and which GPU draws. */
final class PcOptions {
    static final String FULLSCREEN = "pc_fullscreen", MONITOR = "pc_monitor", GPU = "pc_gpu";

    private PcOptions() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("pc", Context.MODE_PRIVATE);
    }

    static boolean fullscreen(Context context) { return prefs(context).getBoolean(FULLSCREEN, true); }
    static void fullscreen(Context context, boolean on) { prefs(context).edit().putBoolean(FULLSCREEN, on).apply(); }
    static int monitor(Context context) { return prefs(context).getInt(MONITOR, 0); }
    static void monitor(Context context, int index) { prefs(context).edit().putInt(MONITOR, index).apply(); }

    /** An index of Vulkan's list, or -1 for the one the game picks. */
    static int gpu(Context context) { return prefs(context).getInt(GPU, -1); }
    static void gpu(Context context, int index) { prefs(context).edit().putInt(GPU, index).apply(); }

    static void arguments(Context context, List<String> args) {
        args.add("--fullscreen=" + fullscreen(context));
        args.add("--monitor=" + monitor(context));
        if (!fullscreen(context)) {
            args.add("--window_width=1280");
            args.add("--window_height=720");
        }
    }
}
