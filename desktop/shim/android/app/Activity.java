package android.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.forzahorizon2.desktop.Host;

public class Activity extends Context {
    public static final int RESULT_OK = -1, RESULT_CANCELED = 0;

    private Intent intent = new Intent();
    private View content;
    private final Window window = new Window(new android.widget.FrameLayout(this));
    private boolean finishing, destroyed;
    public int result = RESULT_CANCELED;
    public Intent resultData;

    /** Host starts it: Android's order. */
    public final void begin(Intent intent, Bundle state) {
        this.intent = intent;
        attachBaseContext(Context.application());
        onCreate(state);
        if (!finishing) onResume();
    }

    public final void pause() { onPause(); }
    public final void resume() { onResume(); }
    public final void newIntent(Intent intent) { onNewIntent(intent); }
    public final void answered(int request, int result, Intent data) { onActivityResult(request, result, data); }

    public final Bundle save() {
        Bundle state = new Bundle();
        onSaveInstanceState(state);
        return state;
    }

    public final void end() {
        destroyed = true;
        onDestroy();
    }

    protected void onCreate(Bundle state) {}
    protected void onNewIntent(Intent intent) {}
    protected void onResume() {}
    protected void onPause() {}
    protected void onDestroy() {}
    protected void onSaveInstanceState(Bundle state) {}
    protected void onActivityResult(int request, int result, Intent data) {}
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {}

    public View contentView() { return content; }

    public void setContentView(View view) {
        content = view;
        Host.requestLayout();
    }

    public Window getWindow() { return window; }
    public WindowManager getWindowManager() { return new WindowManager(); }
    public Intent getIntent() { return intent; }
    public void setIntent(Intent intent) { this.intent = intent; }
    public void setRequestedOrientation(int orientation) {}
    public boolean isFinishing() { return finishing; }
    public boolean isDestroyed() { return destroyed; }
    public void runOnUiThread(Runnable action) { Host.post(action); }
    public void requestPermissions(String[] permissions, int request) {}
    public SharedPreferences getPreferences(int mode) { return getSharedPreferences(getClass().getSimpleName(), mode); }
    public void recreate() { Host.post(() -> Host.recreate(this)); }

    public void setResult(int result, Intent data) {
        this.result = result;
        resultData = data;
    }

    public void finish() {
        if (finishing) return;
        finishing = true;
        Host.post(() -> Host.finished(this));
    }

    @Override
    public void startActivity(Intent intent) { startActivityForResult(intent, -1); }
    public void startActivityForResult(Intent intent, int request) { Host.start(this, intent, request); }
}
