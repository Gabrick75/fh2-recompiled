package android.system;

import java.io.FileDescriptor;

public final class Os {
    public static String readlink(String path) throws ErrnoException {
        try {
            return java.nio.file.Files.readSymbolicLink(java.nio.file.Path.of(path)).toString();
        } catch (java.io.IOException e) {
            throw new ErrnoException(e.toString());
        }
    }

    public static StructStat fstat(FileDescriptor descriptor) throws ErrnoException {
        throw new ErrnoException("fstat");
    }
}
