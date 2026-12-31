package android.content;

import android.net.Uri;

import java.util.HashMap;
import java.util.Map;

public class Intent {
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public static final String ACTION_SEND = "android.intent.action.SEND";
    public static final String ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT";
    public static final String ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE";
    public static final String ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT";
    public static final String CATEGORY_OPENABLE = "android.intent.category.OPENABLE";
    public static final String EXTRA_TITLE = "android.intent.extra.TITLE", EXTRA_STREAM = "android.intent.extra.STREAM";
    public static final String EXTRA_SUBJECT = "android.intent.extra.SUBJECT";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 1, FLAG_GRANT_PERSISTABLE_URI_PERMISSION = 64;

    private String action;
    private Class<?> target;
    private Uri data;
    private final Map<String, Object> extras = new HashMap<>();

    public Intent() {}

    public Intent(String action) {
        this.action = action;
    }

    public Intent(String action, Uri data) {
        this.action = action;
        this.data = data;
    }

    public Intent(Context context, Class<?> target) {
        this.target = target;
    }

    public static Intent createChooser(Intent intent, CharSequence title) { return intent; }

    public String getAction() { return action; }
    public Class<?> target() { return target; }
    public Uri getData() { return data; }

    public Intent setData(Uri data) {
        this.data = data;
        return this;
    }

    public Intent setType(String type) { return this; }
    public Intent addCategory(String category) { return this; }
    public Intent addFlags(int flags) { return this; }
    public Intent putExtra(String key, String value) { return put(key, value); }
    public Intent putExtra(String key, String[] value) { return put(key, value); }
    public Intent putExtra(String key, boolean value) { return put(key, value); }
    public Intent putExtra(String key, android.os.Parcelable value) { return put(key, value); }
    public void removeExtra(String key) { extras.remove(key); }
    public Object extra(String key) { return extras.get(key); }

    private Intent put(String key, Object value) {
        extras.put(key, value);
        return this;
    }

    public String getStringExtra(String key) {
        Object value = extras.get(key);
        return value instanceof String ? (String) value : null;
    }

    public String[] getStringArrayExtra(String key) {
        Object value = extras.get(key);
        return value instanceof String[] ? (String[]) value : null;
    }

    public boolean getBooleanExtra(String key, boolean otherwise) {
        Object value = extras.get(key);
        return value instanceof Boolean ? (Boolean) value : otherwise;
    }
}
