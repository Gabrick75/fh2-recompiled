package com.forzahorizon2.desktop;

import android.content.Intent;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFileChooser;

/** The desktop's own file dialog: zenity or kdialog, whichever there is, or Java's. */
final class Pickers {
    private static final String[] CANCELLED = new String[0];

    private Pickers() {
    }

    /** Null when the player gave up. Blocks: not on the event thread. */
    static Uri pick(Intent intent) {
        boolean folder = Intent.ACTION_OPEN_DOCUMENT_TREE.equals(intent.getAction());
        boolean save = Intent.ACTION_CREATE_DOCUMENT.equals(intent.getAction());
        String name = intent.getStringExtra(Intent.EXTRA_TITLE);
        Object initial = intent.extra("android.provider.extra.INITIAL_URI");
        String home = System.getProperty("user.home");
        String start = initial instanceof Uri && ((Uri) initial).getPath() != null ? ((Uri) initial).getPath() : home;
        if (save) start = new File(home, name == null ? "" : name).getPath();
        else if (!new File(start).isDirectory()) start = home;

        // Zenity 4 opens the parent of a folder it is given: the name of nothing in it (a space) opens the folder itself.
        List<String> zenity = new ArrayList<>(List.of("zenity", "--file-selection", "--filename=" + (save ? start : start + "/ ")));
        if (folder) zenity.add("--directory");
        if (save) zenity.add("--save");
        List<String> kdialog = List.of("kdialog", folder ? "--getexistingdirectory" : save ? "--getsavefilename"
                : "--getopenfilename", start);
        boolean kde = String.valueOf(System.getenv("XDG_CURRENT_DESKTOP")).contains("KDE");
        for (List<String> command : kde ? List.of(kdialog, zenity) : List.of(zenity, kdialog)) {
            String[] answer = run(command);
            if (answer == null) continue;
            return answer.length == 0 ? null : Uri.fromFile(new File(answer[0]));
        }
        return swing(folder, save, start);
    }

    // Null when the program is not there or did not work; empty when the player cancelled.
    private static String[] run(List<String> command) {
        try {
            Process process = clean(new ProcessBuilder(command)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process.getOutputStream().close();
            String line;
            try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                line = in.readLine();
                while (in.readLine() != null) { }
            }
            int exit = process.waitFor();
            if (exit == 0 && line != null && !line.isEmpty()) return new String[] {line};
            return exit == 1 ? CANCELLED : null;
        } catch (java.io.IOException e) {
            return null;
        } catch (InterruptedException e) {
            return CANCELLED;
        }
    }

    /** The system's programs must not get the AppImage's libraries. */
    static ProcessBuilder clean(ProcessBuilder builder) {
        builder.environment().remove("LD_LIBRARY_PATH");
        return builder;
    }

    private static Uri swing(boolean folder, boolean save, String start) {
        Uri[] out = {null};
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                JFileChooser chooser = new JFileChooser(start);
                chooser.setFileSelectionMode(folder ? JFileChooser.DIRECTORIES_ONLY : JFileChooser.FILES_ONLY);
                if (save) chooser.setSelectedFile(new File(start));
                int answer = save ? chooser.showSaveDialog(Host.window()) : chooser.showOpenDialog(Host.window());
                if (answer == JFileChooser.APPROVE_OPTION) out[0] = Uri.fromFile(chooser.getSelectedFile());
            });
        } catch (Exception e) {
            android.util.Log.w("FH2", "file dialog", e);
        }
        return out[0];
    }

    /** A page in the browser, or a folder in the file manager. */
    static boolean open(String address) {
        try {
            clean(new ProcessBuilder("xdg-open", address)).redirectError(ProcessBuilder.Redirect.DISCARD)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }
}
