package com.forzahorizon2.android;

import android.content.Context;
import android.net.Uri;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

import org.json.JSONObject;

/** A computer uses its own Vulkan driver: there is nothing to import. */
final class GpuDrivers {
    static final class Driver {
        final String name = "", library = "";

        boolean isTurnip() { return false; }
    }

    private GpuDrivers() {
    }

    static String gpuName(Context context) { return Diagnostics.gpu().optString("gpu", ""); }
    static boolean isAdreno(Context context) { return false; }
    static List<Driver> list(Context context) { return Collections.emptyList(); }
    static Driver find(Context context, String name) { return null; }
    static Driver importZip(Context context, Uri zip) throws IOException { throw new IOException(zip.toString()); }
    static void remove(Context context, Driver driver) {}
    static JSONObject lastProbe(Context context, String name) { return null; }
    static void saveProbe(Context context, String name, String report) {}

    static void arguments(Context context, List<String> args) {
        int gpu = PcOptions.gpu(context);
        if (gpu >= 0) args.add("--vulkan_device=" + gpu);
    }
}
