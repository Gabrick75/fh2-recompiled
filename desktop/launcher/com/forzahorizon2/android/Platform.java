package com.forzahorizon2.android;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;

import java.awt.DisplayMode;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

import static com.forzahorizon2.android.AppLanguage.tr;

/** The computer's side of the launcher (see the Android one). */
final class Platform {
    static final boolean PHONE = false;
    static final String GAME_FOLDER = "ForzaHorizon2";  // in the launcher's data folder

    private Platform() {
    }

    static GraphicsDevice[] monitors() {
        return GraphicsEnvironment.isHeadless() ? new GraphicsDevice[0]
                : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
    }

    static LinearLayout windowRows(Activity activity, Menu ui) {
        GraphicsDevice[] monitors = monitors();
        View monitorRow = null;
        if (monitors.length > 1) {
            String[] labels = new String[monitors.length];
            for (int i = 0; i < labels.length; i++) {
                DisplayMode mode = monitors[i].getDisplayMode();
                labels[i] = (i + 1) + " · " + mode.getWidth() + "×" + mode.getHeight();
            }
            monitorRow = ui.dropdownRow(tr(R.string.pc_monitor), tr(R.string.pc_monitor_description), labels,
                    Math.min(PcOptions.monitor(activity), labels.length - 1), i -> PcOptions.monitor(activity, i));
        }
        LinearLayout section = ui.column();
        section.addView(ui.header(tr(R.string.pc_window)));
        section.addView(ui.group(ui.toggleRow(tr(R.string.pc_fullscreen), tr(R.string.pc_fullscreen_description),
                PcOptions.fullscreen(activity), on -> PcOptions.fullscreen(activity, on)), monitorRow));
        return section;
    }

    static LinearLayout gpuRows(Activity activity, Menu ui) {
        JSONArray gpus = Diagnostics.gpus();
        if (gpus.length() == 0) {
            return ui.group(ui.statusRow(tr(R.string.pc_gpu), tr(R.string.pc_no_gpu), false, tr(R.string.pc_missing)));
        }
        // Drawing by the processor (llvmpipe) is only there when there is nothing else.
        List<JSONObject> shown = new ArrayList<>();
        for (int i = 0; i < gpus.length(); i++) {
            if (!Diagnostics.software(gpus.optJSONObject(i))) shown.add(gpus.optJSONObject(i));
        }
        if (shown.isEmpty()) shown.add(gpus.optJSONObject(0));
        List<View> rows = new ArrayList<>();
        if (shown.size() > 1) {
            String[] labels = new String[shown.size() + 1];
            int chosen = 0;
            labels[0] = tr(R.string.pc_gpu_automatic);
            for (int i = 0; i < shown.size(); i++) {
                labels[i + 1] = shown.get(i).optString("gpu", "GPU " + i).replaceAll(" \\(.*", "");
                if (shown.get(i).optInt("index") == PcOptions.gpu(activity)) chosen = i + 1;
            }
            rows.add(ui.dropdownRow(tr(R.string.pc_gpu), tr(R.string.pc_gpu_description), labels, chosen,
                    i -> PcOptions.gpu(activity, i == 0 ? -1 : shown.get(i - 1).optInt("index"))));
        }
        for (JSONObject gpu : shown) {
            boolean works = gpu.optBoolean("compatible");
            rows.add(ui.statusRow(gpu.optString("gpu"), "Vulkan " + gpu.optString("vulkan") + " · "
                    + gpu.optString("driverName") + " " + gpu.optString("driverInfo"), works,
                    tr(works ? R.string.pc_compatible : R.string.pc_missing)));
        }
        return ui.group(rows.toArray(new View[0]));
    }
}
