package com.forzahorizon2.android;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Whether the native renderer's shader library (fh2_shaders.nfsp) can draw the game, checked without loading it.
 * Without it, or with an outdated one, the game runs and sounds but the screen stays black: the renderer skips
 * every draw whose shader is not there.
 *
 * <p>The file (app/src/nativo/nfsmw_shader_library.cpp): "NFSSPV\0\0", format version, number of shaders and a hash of
 * 64 bits; then, per shader, its original size, its SPIR-V words, a hash of 64 bits and both contents.
 */
final class ShaderLibrary {
    static final int FOUND = 0, MISSING = 1, OLD = 2, DAMAGED = 3;

    // The current library. The one before had 3,247 and lacks shaders the game uses from its first screen on.
    private static final int SHADERS = 3730;
    private static final byte[] SIGNATURE = {'N', 'F', 'S', 'S', 'P', 'V', 0, 0};

    private static volatile String checked;
    private static volatile int state;

    private ShaderLibrary() { }

    /** From the header alone, for the screens: a copy cut short shows as found until {@link #state} has read it. */
    static int quickState(File file) {
        if (!file.isFile()) return MISSING;
        if (key(file).equals(checked)) return state;
        return read(file, false);
    }

    /** The whole file's structure, thousands of short reads: off the main thread. Once per file. */
    static synchronized int state(File file) {
        if (!file.isFile()) return MISSING;
        String key = key(file);
        if (!key.equals(checked)) {
            state = read(file, true);
            checked = key;
        }
        return state;
    }

    private static String key(File file) {
        return file.getPath() + '|' + file.length() + '|' + file.lastModified();
    }

    private static int read(File file, boolean whole) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long length = in.length();
            byte[] signature = new byte[SIGNATURE.length];
            if (length < 24) return DAMAGED;
            in.readFully(signature);
            if (!java.util.Arrays.equals(signature, SIGNATURE) || word(in) != 1) return DAMAGED;
            int shaders = word(in);
            if (shaders <= 0) return DAMAGED;
            if (shaders < SHADERS) return OLD;
            if (!whole) return FOUND;
            // A copy cut short keeps a good header: the sizes have to end where the file does.
            long position = 24;
            for (int i = 0; i < shaders; i++) {
                if (position + 16 > length) return DAMAGED;
                in.seek(position);
                byte[] sizes = new byte[8];
                in.readFully(sizes);
                position += 16 + word(sizes, 0) + word(sizes, 4) * 4;
            }
            return position == length ? FOUND : DAMAGED;
        } catch (IOException error) {
            return DAMAGED;
        }
    }

    private static int word(RandomAccessFile in) throws IOException {
        byte[] bytes = new byte[4];
        in.readFully(bytes);
        return (int) word(bytes, 0);
    }

    // Unsigned, little endian.
    private static long word(byte[] bytes, int at) {
        return (bytes[at] & 0xFFL) | (bytes[at + 1] & 0xFFL) << 8 | (bytes[at + 2] & 0xFFL) << 16
                | (bytes[at + 3] & 0xFFL) << 24;
    }
}
