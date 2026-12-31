package com.forzahorizon2.desktop;

import android.content.Intent;

import com.forzahorizon2.android.MainActivity;

import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

/**
 * fh2-recompiled [--play] [--option=value ...]
 *
 * --play starts the game at once with the saved options; the others go to the game in place of the launcher's own.
 */
public final class Main {
    public static void main(String[] arguments) {
        List<String> extra = new ArrayList<>();
        boolean play = false;
        for (String argument : arguments) {
            if (argument.equals("--play")) play = true;
            else if (argument.startsWith("--")) extra.add(argument);
        }
        Intent intent = new Intent();
        if (play) intent.putExtra("fh2.banco", true).putExtra("fh2.args", extra.toArray(new String[0]));
        try {  // the window's class, which ties it to the .desktop file's icon
            java.awt.Toolkit toolkit = java.awt.Toolkit.getDefaultToolkit();
            java.lang.reflect.Field name = toolkit.getClass().getDeclaredField("awtAppClassName");
            name.setAccessible(true);
            name.set(toolkit, "fh2-recompiled");
        } catch (ReflectiveOperationException | RuntimeException e) {
            // another toolkit
        }
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> android.util.Log.e("FH2", "in " + thread.getName(), e));
        SwingUtilities.invokeLater(() -> Host.open(new MainActivity(), intent));
    }
}
