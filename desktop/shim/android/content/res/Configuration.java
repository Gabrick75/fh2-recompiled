package android.content.res;

import android.os.LocaleList;

public class Configuration {
    private LocaleList locales;

    public Configuration() {
        locales = new LocaleList(java.util.Locale.getDefault());
    }

    public Configuration(Configuration other) {
        locales = other.locales;
    }

    public LocaleList getLocales() { return locales; }
    public void setLocales(LocaleList locales) { this.locales = locales; }
}
