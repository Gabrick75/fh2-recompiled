package android.content;

import com.forzahorizon2.desktop.Folders;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import org.json.JSONObject;

/** One JSON file per name, in the settings folder. */
public class SharedPreferences {
    private static final Map<String, SharedPreferences> OPEN = new HashMap<>();

    private final File file;
    private final Map<String, Object> values = new TreeMap<>();

    public static synchronized SharedPreferences open(String name) {
        return OPEN.computeIfAbsent(name, SharedPreferences::new);
    }

    private SharedPreferences(String name) {
        file = new File(Folders.config(), name + ".json");
        if (!file.isFile()) return;
        try {
            JSONObject saved = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (String key : saved.keySet()) values.put(key, saved.get(key));
        } catch (IOException | org.json.JSONException e) {
            android.util.Log.w("FH2", "settings not read: " + file, e);
        }
    }

    public synchronized boolean contains(String key) { return values.containsKey(key); }

    public synchronized boolean getBoolean(String key, boolean otherwise) {
        Object value = values.get(key);
        return value instanceof Boolean ? (Boolean) value : otherwise;
    }

    public synchronized float getFloat(String key, float otherwise) {
        Object value = values.get(key);
        return value instanceof Number ? ((Number) value).floatValue() : otherwise;
    }

    public synchronized int getInt(String key, int otherwise) {
        Object value = values.get(key);
        return value instanceof Number ? ((Number) value).intValue() : otherwise;
    }

    public synchronized String getString(String key, String otherwise) {
        Object value = values.get(key);
        return value instanceof String ? (String) value : otherwise;
    }

    public synchronized Map<String, Object> getAll() { return new TreeMap<>(values); }

    private synchronized boolean apply(Map<String, Object> changes) {
        for (Map.Entry<String, Object> change : changes.entrySet()) {
            if (change.getValue() == null) values.remove(change.getKey());
            else values.put(change.getKey(), change.getValue());
        }
        File next = new File(file.getPath() + ".new");
        try {
            file.getParentFile().mkdirs();
            Files.write(next.toPath(), new JSONObject(values).toString(2).getBytes(StandardCharsets.UTF_8));
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException e) {
            android.util.Log.e("FH2", "settings not saved: " + file, e);
            return false;
        }
    }

    public Editor edit() { return new Editor(); }

    public class Editor {
        private final Map<String, Object> changes = new HashMap<>();

        public Editor putBoolean(String key, boolean value) { return put(key, value); }
        public Editor putFloat(String key, float value) { return put(key, (double) value); }
        public Editor putInt(String key, int value) { return put(key, value); }
        public Editor putString(String key, String value) { return put(key, value); }
        public Editor remove(String key) { return put(key, null); }

        private Editor put(String key, Object value) {
            changes.put(key, value);
            return this;
        }

        public void apply() { SharedPreferences.this.apply(changes); }
        public boolean commit() { return SharedPreferences.this.apply(changes); }
    }
}
