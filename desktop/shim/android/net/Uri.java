package android.net;

import java.io.File;
import java.net.URI;

public class Uri implements android.os.Parcelable {
    private final String text;

    private Uri(String text) {
        this.text = text;
    }

    public static Uri parse(String text) { return new Uri(text); }

    public static Uri fromFile(File file) {
        try {
            return new Uri(new URI("file", "", file.getAbsolutePath(), null).toASCIIString());
        } catch (java.net.URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public static Uri fromParts(String scheme, String part, String fragment) { return new Uri(scheme + ":" + part); }

    private URI uri() {
        try {
            return new URI(text);
        } catch (java.net.URISyntaxException e) {
            return URI.create("");
        }
    }

    public String getScheme() { return uri().getScheme(); }
    public String getAuthority() { return uri().getAuthority(); }
    public String getPath() { return uri().getPath(); }
    public String getLastPathSegment() { return getPath() == null ? null : new File(getPath()).getName(); }
    @Override public String toString() { return text; }
    @Override public boolean equals(Object other) { return other instanceof Uri && ((Uri) other).text.equals(text); }
    @Override public int hashCode() { return text.hashCode(); }
}
