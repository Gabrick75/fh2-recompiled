package android.content.res;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.ImageDrawable;
import android.graphics.drawable.VectorDrawable;
import android.util.DisplayMetrics;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * The Android launcher's own resources, packed under /res by build_launcher.sh. A folder ending in "-desktop" holds
 * the texts that read differently on a computer and wins over the phone's.
 */
public class Resources {
    private static final Resources SYSTEM = new Resources(new Configuration());
    private static final Map<Integer, String> NAMES = new HashMap<>();
    private static final Map<String, Map<String, String>> STRINGS = new HashMap<>();

    static {
        for (Class<?> type : com.forzahorizon2.android.R.class.getDeclaredClasses()) {
            for (java.lang.reflect.Field field : type.getFields()) {
                try {
                    NAMES.put(field.getInt(null), type.getSimpleName() + "/" + field.getName());
                } catch (IllegalAccessException e) {
                    throw new AssertionError(e);
                }
            }
        }
    }

    private final Configuration configuration;

    public Resources(Configuration configuration) {
        this.configuration = configuration;
    }

    public static Resources getSystem() { return SYSTEM; }
    public Configuration getConfiguration() { return configuration; }
    public DisplayMetrics getDisplayMetrics() { return com.forzahorizon2.desktop.Host.metrics(); }

    public String getString(int id) {
        String name = NAMES.get(id).substring("string/".length());
        String language = configuration.getLocales().get(0).getLanguage();
        for (String folder : new String[] {"values-" + language, "values"}) {
            for (String kind : new String[] {folder + "-desktop", folder}) {
                String text = strings(kind).get(name);
                if (text != null) return text;
            }
        }
        throw new IllegalArgumentException("no text " + name);
    }

    public String getString(int id, Object... args) {
        return String.format(configuration.getLocales().get(0), getString(id), args);
    }

    public Drawable getDrawable(int id) {
        String name = NAMES.get(id);
        try (InputStream in = Resources.class.getResourceAsStream("/res/" + name + ".xml")) {
            if (in != null) return new VectorDrawable(in, getDisplayMetrics().density);
        } catch (Exception e) {
            throw new IllegalStateException("drawable " + name, e);
        }
        try (InputStream in = Resources.class.getResourceAsStream("/res/" + name + ".png")) {
            return new ImageDrawable.Image(javax.imageio.ImageIO.read(in));
        } catch (Exception e) {
            throw new IllegalStateException("drawable " + name, e);
        }
    }

    private static synchronized Map<String, String> strings(String folder) {
        return STRINGS.computeIfAbsent(folder, f -> {
            Map<String, String> all = new HashMap<>();
            try (InputStream in = Resources.class.getResourceAsStream("/res/" + f + "/strings.xml")) {
                if (in == null) return all;
                NodeList list = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in)
                        .getElementsByTagName("string");
                for (int i = 0; i < list.getLength(); i++) {
                    Element e = (Element) list.item(i);
                    all.put(e.getAttribute("name"), unescape(e.getTextContent()));
                }
            } catch (Exception e) {
                throw new IllegalStateException("texts " + f, e);
            }
            return all;
        });
    }

    // As aapt reads a text: runs of space are one unless quoted, and \ escapes.
    static String unescape(String raw) {
        StringBuilder out = new StringBuilder();
        boolean quoted = false, space = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                if (space && out.length() > 0) out.append(' ');
                space = false;
                char next = raw.charAt(++i);
                if (next == 'n') out.append('\n');
                else if (next == 't') out.append('\t');
                else if (next == 'u' && i + 4 < raw.length()) {
                    out.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16));
                    i += 4;
                } else out.append(next);
            } else if (c == '"') {
                if (space && out.length() > 0) out.append(' ');
                space = false;
                quoted = !quoted;
            } else if (!quoted && (c == ' ' || c == '\n' || c == '\t' || c == '\r')) {
                space = true;
            } else {
                if (space && out.length() > 0) out.append(' ');
                space = false;
                out.append(c);
            }
        }
        return out.toString();
    }
}
