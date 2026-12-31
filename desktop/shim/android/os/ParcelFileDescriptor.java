package android.os;

import java.io.Closeable;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;

public class ParcelFileDescriptor implements Parcelable, Closeable {
    private final FileInputStream in;

    public ParcelFileDescriptor(FileInputStream in) {
        this.in = in;
    }

    public int getFd() { return -1; }

    public FileDescriptor getFileDescriptor() {
        try {
            return in.getFD();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void close() throws IOException { in.close(); }
}
