package android.graphics;

import java.awt.Font;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Android's system fonts: Roboto, which comes with the launcher (/fonts). */
public class Typeface {
    public static final int NORMAL = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;
    public static final Typeface DEFAULT = new Typeface("sans-serif", NORMAL);
    private static final Map<String, Font> FILES = new HashMap<>();

    public final String family;
    public final int style;

    private Typeface(String family, int style) {
        this.family = family;
        this.style = style;
    }

    public static Typeface create(String family, int style) {
        return new Typeface(family, style);
    }

    public Typeface bold() {
        return new Typeface(family, style | BOLD);
    }

    public Font awt(float size) {
        boolean bold = (style & BOLD) != 0, italic = (style & ITALIC) != 0;
        String weight = bold ? "Bold" : family.endsWith("-medium") ? "Medium" : "Regular";
        String name = family.startsWith("sans-serif-condensed")
                ? bold && italic ? "RobotoCondensed-BoldItalic" : "RobotoCondensed-" + (bold ? "Bold" : "Regular")
                : "Roboto-" + weight;
        return file(name).deriveFont(size);
    }

    private static synchronized Font file(String name) {
        return FILES.computeIfAbsent(name, n -> {
            try (InputStream in = Typeface.class.getResourceAsStream("/fonts/" + n + ".ttf")) {
                return Font.createFont(Font.TRUETYPE_FONT, in);
            } catch (Exception e) {
                android.util.Log.w("FH2", "font " + n, e);
                return new Font(Font.SANS_SERIF, Font.PLAIN, 1);
            }
        });
    }
}
