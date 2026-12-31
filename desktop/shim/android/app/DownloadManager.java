package android.app;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Downloads in this process: one that was going on when the launcher closed is gone, and says so. */
public class DownloadManager {
    public static final int STATUS_RUNNING = 2, STATUS_SUCCESSFUL = 8, STATUS_FAILED = 16;
    public static final String COLUMN_STATUS = "status", COLUMN_TOTAL_SIZE_BYTES = "total_size",
            COLUMN_BYTES_DOWNLOADED_SO_FAR = "bytes_so_far";

    private static final DownloadManager INSTANCE = new DownloadManager();

    private static final class Download {
        volatile int status = STATUS_RUNNING;
        volatile long size = -1, got;
        volatile boolean removed;
    }

    public static class Request {
        private final Uri uri;
        private final Map<String, String> headers = new HashMap<>();
        private File file;

        public Request(Uri uri) {
            this.uri = uri;
        }

        public Request setTitle(CharSequence title) { return this; }

        public Request setDestinationInExternalFilesDir(Context context, String type, String name) {
            file = new File(context.getExternalFilesDir(type), name);
            return this;
        }

        public Request addRequestHeader(String name, String value) {
            headers.put(name, value);
            return this;
        }
    }

    public static class Query {
        private long id;

        public Query setFilterById(long... ids) {
            id = ids[0];
            return this;
        }
    }

    private final Map<Long, Download> downloads = new HashMap<>();

    public static DownloadManager get() { return INSTANCE; }

    public synchronized long enqueue(Request request) {
        long id = System.currentTimeMillis();
        Download download = new Download();
        downloads.put(id, download);
        Thread thread = new Thread(() -> run(request, download), "download");
        thread.setDaemon(true);
        thread.start();
        return id;
    }

    public synchronized Cursor query(Query query) {
        Download d = downloads.get(query.id);
        return new Cursor(new String[] {COLUMN_STATUS, COLUMN_TOTAL_SIZE_BYTES, COLUMN_BYTES_DOWNLOADED_SO_FAR},
                d == null ? List.of() : List.<Object[]>of(new Object[] {d.status, d.size, d.got}));
    }

    public synchronized int remove(long... ids) {
        Download d = downloads.remove(ids[0]);
        if (d != null) d.removed = true;
        return d == null ? 0 : 1;
    }

    private static void run(Request request, Download download) {
        try {
            HttpURLConnection connection = (HttpURLConnection) URI.create(request.uri.toString()).toURL().openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(60000);
            for (Map.Entry<String, String> header : request.headers.entrySet()) {
                connection.setRequestProperty(header.getKey(), header.getValue());
            }
            if (connection.getResponseCode() != 200) throw new java.io.IOException("HTTP " + connection.getResponseCode());
            download.size = connection.getContentLengthLong();
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(request.file)) {
                byte[] buffer = new byte[1 << 16];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    if (download.removed) return;
                    out.write(buffer, 0, n);
                    download.got += n;
                }
            }
            boolean whole = download.size < 0 || download.got == download.size;
            download.status = whole ? STATUS_SUCCESSFUL : STATUS_FAILED;
        } catch (Exception e) {
            android.util.Log.w("FH2", "download", e);
            download.status = STATUS_FAILED;
        }
    }
}
