package com.forzahorizon2.android;

import static com.forzahorizon2.android.AppLanguage.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.ref.WeakReference;

/**
 * The video driver stopped responding (VK_ERROR_DEVICE_LOST) and the game cannot go on: says so and offers the
 * system's driver. The notice is written down first, so if it cannot be shown over the game (or Android closes the
 * game before the player answers), the launcher shows it the next time it opens.
 */
final class GpuLoss {
    private static final String TAG = "FH2";
    private static final String PENDING = "pending";

    private static volatile WeakReference<Activity> game = new WeakReference<>(null);

    private GpuLoss() {}

    private static native void nativeStart();

    /** After the game's library is loaded, before the game runs. */
    static void start(Activity activity) {
        game = new WeakReference<>(activity);
        nativeStart();
    }

    /** From the native side (android_gpu_perdida.cpp), on the renderer's or the presenter's thread. */
    @SuppressWarnings("unused")
    private static void lost() {
        Activity activity = game.get();
        if (activity == null) return;
        Log.e(TAG, "Video driver failure (device lost): the game stopped");
        // commit, not apply: the process may not live long.
        prefs(activity).edit().putBoolean(PENDING, true).commit();
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            show(activity, () -> android.os.Process.killProcess(android.os.Process.myPid()));
        });
    }

    /** The launcher: the notice the game could not show, if any. */
    static void showPending(Activity launcher, Runnable driverChanged) {
        if (!prefs(launcher).getBoolean(PENDING, false)) return;
        // Once: the launcher calls this every time it comes to the front.
        prefs(launcher).edit().remove(PENDING).commit();
        show(launcher, driverChanged);
    }

    private static void show(Activity activity, Runnable answered) {
        String driver = GameOptions.get(activity, GameOptions.DRIVER);
        Runnable done = () -> {
            prefs(activity).edit().remove(PENDING).commit();
            answered.run();
        };
        AlertDialog.Builder dialog =
                new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(tr(R.string.video_driver_failed))
                        .setCancelable(false)
                        .setNegativeButton(tr(R.string.close), (d, which) -> done.run());
        if (driver.isEmpty()) {
            dialog.setMessage(tr(R.string.video_driver_failed_system));
        } else {
            dialog.setMessage(tr(R.string.video_driver_failed_imported, driver));
            dialog.setPositiveButton(tr(R.string.use_the_system_driver), (d, which) -> {
                GameOptions.prefs(activity).edit().putString(GameOptions.DRIVER, "").commit();
                done.run();
            });
        }
        dialog.show();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("fh2_gpu_loss", Context.MODE_PRIVATE);
    }
}
