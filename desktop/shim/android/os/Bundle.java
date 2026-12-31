package android.os;

import java.util.HashMap;
import java.util.Map;

public class Bundle {
    private final Map<String, Object> values = new HashMap<>();

    public void putInt(String key, int value) { values.put(key, value); }

    public int getInt(String key, int otherwise) {
        Object value = values.get(key);
        return value instanceof Integer ? (Integer) value : otherwise;
    }
}
