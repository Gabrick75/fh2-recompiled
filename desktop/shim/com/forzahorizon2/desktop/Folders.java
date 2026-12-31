package com.forzahorizon2.desktop;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/** Where the launcher keeps its things (XDG), all under names of its own. */
public final class Folders {
    private static final String NAME = "fh2-recompiled";
    private static File log;

    private Folders() {
    }

    private static File xdg(String variable, String otherwise) {
        String set = System.getenv(variable);
        File base = set != null && set.startsWith("/") ? new File(set) : new File(System.getProperty("user.home"), otherwise);
        return new File(base, NAME);
    }

    /** Saves, their backups, logs, downloads. */
    public static File data() { return xdg("XDG_DATA_HOME", ".local/share"); }

    /** The launcher's options. */
    public static File config() { return xdg("XDG_CONFIG_HOME", ".config"); }

    /** The game's shader and cache files. */
    public static File cache() { return xdg("XDG_CACHE_HOME", ".cache"); }

    public static File logs() { return new File(data(), "logs"); }

    /** Where fh2 and the resources are: the AppImage's folder, or the build's. */
    public static File install() { return new File(System.getProperty("fh2.install", ".")); }

    public static synchronized void log(String line) {
        try {
            if (log == null) {
                logs().mkdirs();
                log = new File(logs(), "launcher.log");
                if (log.length() > 512 << 10) log.delete();
            }
            try (FileWriter out = new FileWriter(log, true)) {
                out.write(line);
            }
        } catch (IOException e) {
            // the terminal has it
        }
    }
}
