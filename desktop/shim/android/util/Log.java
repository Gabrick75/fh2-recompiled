package android.util;

import java.io.PrintWriter;
import java.io.StringWriter;

/** To the terminal, and to launcher.log in the data folder. */
public final class Log {
    public static int i(String tag, String text) { return write('I', tag, text, null); }
    public static int w(String tag, String text) { return write('W', tag, text, null); }
    public static int w(String tag, String text, Throwable e) { return write('W', tag, text, e); }
    public static int e(String tag, String text) { return write('E', tag, text, null); }
    public static int e(String tag, String text, Throwable e) { return write('E', tag, text, e); }

    private static synchronized int write(char level, String tag, String text, Throwable e) {
        StringWriter line = new StringWriter();
        line.append(java.time.LocalDateTime.now().withNano(0).toString()).append(' ').append(level).append(' ')
                .append(tag).append(": ").append(text).append('\n');
        if (e != null) e.printStackTrace(new PrintWriter(line, true));
        System.err.print(line);
        com.forzahorizon2.desktop.Folders.log(line.toString());
        return 0;
    }
}
