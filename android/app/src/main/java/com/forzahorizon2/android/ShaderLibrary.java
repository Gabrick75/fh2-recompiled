package com.forzahorizon2.android;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Whether the native renderer's shader library (fh2_shaders.nfsp) can draw the game, checked without loading it.
 * Without it, or with an outdated one, the game runs and sounds but the screen stays black: the renderer skips
 * every draw whose shader is not there. One from an older version of the app ({@link #OUTDATED}) plays, without the
 * shaders' latest changes.
 *
 * <p>The file (app/src/nativo/nfsmw_shader_library.cpp): "NFSSPV\0\0", format version, number of shaders and a hash of
 * 64 bits; then, per shader, its original size, its SPIR-V words, a hash of 64 bits and both contents.
 * The library's version (tools/xenos/versao_biblioteca.py) is in the low half of the SPIR-V's third word.
 */
final class ShaderLibrary {
    static final int FOUND = 0, MISSING = 1, OLD = 2, DAMAGED = 3, OUTDATED = 4;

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
            int complete = version(in, length) < number(BuildConfig.SHADER_LIBRARY) ? OUTDATED : FOUND;
            if (!whole) return complete;
            // A copy cut short keeps a good header: the sizes have to end where the file does.
            long position = 24;
            for (int i = 0; i < shaders; i++) {
                if (position + 16 > length) return DAMAGED;
                in.seek(position);
                byte[] sizes = new byte[8];
                in.readFully(sizes);
                position += 16 + word(sizes, 0) + word(sizes, 4) * 4;
            }
            return position == length ? complete : DAMAGED;
        } catch (IOException error) {
            return DAMAGED;
        }
    }

    /** The version it was made with, as "0.5.1"; null in one from before they had it, or that cannot be read. */
    static String version(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            int version = version(in, in.length());
            return version == 0 ? null : version / 10000 + "." + version / 100 % 100 + "." + version % 100;
        } catch (IOException error) {
            return null;
        }
    }

    // As stored: 501 for 0.5.1, 0 without one. From the first shader (all have it).
    private static int version(RandomAccessFile in, long length) throws IOException {
        if (length < 28) return 0;
        in.seek(24);
        long spirv = 24 + 16 + (word(in) & 0xFFFFFFFFL);
        if (spirv + 12 > length) return 0;
        in.seek(spirv + 8);
        return word(in) & 0xFFFF;
    }

    private static int number(String version) {
        String[] parts = version.split("\\.");
        return Integer.parseInt(parts[0]) * 10000 + Integer.parseInt(parts[1]) * 100 + Integer.parseInt(parts[2]);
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
