package com.forzahorizon2.android;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * Installs the Forza Horizon 2 XE v1.2 archive, as its author published it (.7z), without extracting it whole: its
 * 175 car and wheel folders (3.4 GB) become a zip each, as the game keeps its own (about 1.2 GB). The rest of media/
 * is written as it is. No Android class here: it also runs on the PC (main).
 */
final class CarModArchive {
    static final long SIZE = 910485642L;
    static final String SHA256 = "8efb100695e862d1ca81f0fbeaffeac997b50f39bb59248cf1e13fe62ef812e4";
    static final long INSTALLED_SIZE = 1400L << 20;  // room to ask for: 1.2 GB and some to spare

    interface Progress {
        /** Called often, with 0 to 1. Throwing stops the work. */
        void at(double done) throws IOException;
    }

    // Folders named as a zip of the game: a zip of theirs would hide the whole original, a loose file only its own.
    private static final Set<String> LOOSE = new HashSet<>(Arrays.asList(
            "cars/aud_rs4_06", "cars/che_camaross_69", "cars/fer_f12_13", "cars/mer_sl65amg_09", "cars/pag_huayra_12",
            "wheels/aud_rs4_06", "wheels/ben_continentalgt_11"));

    private static final int IN_FLIGHT_KB = 48 << 10;  // of files read and not written yet

    private CarModArchive() {
    }

    /** Whether this is the archive the installer knows, byte for byte. */
    static boolean verify(FileChannel archive, Progress progress) throws IOException {
        if (archive.size() != SIZE) return false;
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        ByteBuffer buffer = ByteBuffer.allocate(1 << 20);
        for (long at = 0; at < SIZE; ) {
            buffer.clear();
            int count = archive.read(buffer, at);
            if (count <= 0) return false;
            digest.update(buffer.array(), 0, count);
            at += count;
            progress.at((double) at / SIZE);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", b));
        return SHA256.contentEquals(hex);
    }

    /** Installs into `target`, which must not exist: it only appears once complete. */
    static void install(FileChannel archive, File target, Progress progress) throws IOException {
        File staging = new File(target.getParentFile(), "." + target.getName() + ".installing");
        delete(staging);
        if (!staging.mkdirs()) throw new IOException(staging.getPath());
        ExecutorService pool = Executors.newFixedThreadPool(
                Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 2)));
        Semaphore room = new Semaphore(IN_FLIGHT_KB);
        Map<String, ZipWriter> zips = new HashMap<>();
        List<Future<?>> pending = new ArrayList<>();
        boolean complete = false;
        try (SevenZFile input = new SevenZFile(archive.position(0))) {
            long total = 0, done = 0;
            for (SevenZArchiveEntry entry : input.getEntries()) total += entry.getSize();
            for (SevenZArchiveEntry entry; (entry = input.getNextEntry()) != null; ) {
                done += entry.getSize();
                progress.at((double) done / Math.max(1, total));
                String path = mediaPath(entry);
                if (path == null) continue;
                byte[] data = new byte[(int) entry.getSize()];
                for (int at = 0, count; at < data.length; at += count) {
                    count = input.read(data, at, data.length - at);
                    if (count <= 0) throw new IOException(path);
                }

                String[] parts = path.split("/", 3);
                boolean car = parts.length == 3 && (parts[0].equalsIgnoreCase("cars") ||
                        parts[0].equalsIgnoreCase("wheels")) &&
                        !LOOSE.contains((parts[0] + "/" + parts[1]).toLowerCase(Locale.ROOT));
                if (!car) {
                    File file = new File(new File(staging, "media"), path);
                    File folder = file.getParentFile();
                    if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(folder.getPath());
                    try (OutputStream out = new FileOutputStream(file)) {
                        out.write(data);
                    }
                    continue;
                }

                String name = parts[0] + "/" + parts[1] + ".zip";
                ZipWriter zip = zips.get(name);
                if (zip == null) {
                    zip = new ZipWriter(new File(new File(staging, "media"), name));
                    zips.put(name, zip);
                }
                ZipWriter writer = zip;
                int cost = Math.min(IN_FLIGHT_KB, (data.length >> 10) + 1);
                room.acquire(cost);
                pending.add(pool.submit(() -> {
                    try {
                        writer.add(parts[2], data);
                    } finally {
                        room.release(cost);
                    }
                    return null;
                }));
                // A full disk is reported at once, not after the whole archive.
                while (!pending.isEmpty() && pending.get(0).isDone()) pending.remove(0).get();
            }
            for (Future<?> file : pending) file.get();
            for (ZipWriter zip : zips.values()) zip.finish();
            if (zips.isEmpty()) throw new IOException("no cars");
            delete(target);
            if (!staging.renameTo(target)) throw new IOException(target.getPath());
            complete = true;
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            pool.shutdownNow();
            for (ZipWriter zip : zips.values()) zip.close();
            if (!complete) delete(staging);
        }
    }

    /** The path under media/ of a file the game uses, or null. What is left out: see app/src/fh2_carros.cpp. */
    private static String mediaPath(SevenZArchiveEntry entry) throws IOException {
        if (entry.isDirectory() || entry.getSize() <= 0) return null;
        String path = entry.getName().replace('\\', '/');
        String lower = path.toLowerCase(Locale.ROOT);
        int media = lower.startsWith("media/") ? 0 : lower.indexOf("/media/") + 1;
        if (media == 0 && !lower.startsWith("media/")) return null;
        path = path.substring(media + "media/".length());
        lower = path.toLowerCase(Locale.ROOT);
        if (lower.startsWith("shaders/") || lower.endsWith(".psd")) return null;
        if (Arrays.asList(path.split("/")).contains("..")) throw new IOException(path);
        return path;
    }

    static void delete(File file) throws IOException {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) delete(child);
        if (file.exists() && !file.delete()) throw new IOException(file.getPath());
    }

    /**
     * A zip as the game's own: sizes in the local headers and no data descriptors, which ZipOutputStream would write.
     * Files are compressed on the caller's thread and written one at a time, in any order.
     */
    private static final class ZipWriter {
        private static final int LOCAL = 0x04034b50, CENTRAL = 0x02014b50, END = 0x06054b50;
        private static final int DOS_TIME = 0, DOS_DATE = (2015 - 1980) << 9 | 9 << 5 | 29;  // the mod's

        private final RandomAccessFile file;
        private final ByteArrayOutputStream directory = new ByteArrayOutputStream();
        private int entries;

        ZipWriter(File path) throws IOException {
            File folder = path.getParentFile();
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(folder.getPath());
            file = new RandomAccessFile(path, "rw");
        }

        void add(String name, byte[] data) throws IOException {
            CRC32 crc = new CRC32();
            crc.update(data);
            byte[] packed = new byte[data.length];
            Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
            deflater.setInput(data);
            deflater.finish();
            int length = deflater.deflate(packed);
            boolean smaller = deflater.finished() && length < data.length;
            deflater.end();
            if (!smaller) {
                packed = data;
                length = data.length;
            }

            byte[] path = name.getBytes(StandardCharsets.UTF_8);
            Record common = new Record().u16(smaller ? 20 : 10).u16(0).u16(smaller ? 8 : 0).u16(DOS_TIME).u16(DOS_DATE)
                    .u32(crc.getValue()).u32(length).u32(data.length).u16(path.length).u16(0);
            synchronized (this) {
                long offset = file.getFilePointer();
                file.write(new Record().u32(LOCAL).bytes(common).bytes(path).toByteArray());
                file.write(packed, 0, length);
                new Record().u32(CENTRAL).u16(20).bytes(common).u16(0).u16(0).u16(0).u32(0).u32(offset).bytes(path)
                        .writeTo(directory);
                ++entries;
            }
        }

        synchronized void finish() throws IOException {
            long offset = file.getFilePointer();
            file.write(directory.toByteArray());
            file.write(new Record().u32(END).u16(0).u16(0).u16(entries).u16(entries).u32(directory.size()).u32(offset)
                    .u16(0).toByteArray());
            file.close();
        }

        void close() {
            try {
                file.close();
            } catch (IOException ignored) {
                // finished, or thrown away with the folder
            }
        }
    }

    /** Little-endian fields. */
    private static final class Record extends ByteArrayOutputStream {
        Record u16(int value) {
            write(value);
            write(value >> 8);
            return this;
        }

        Record u32(long value) {
            return u16((int) value).u16((int) (value >> 16));
        }

        Record bytes(byte[] value) {
            write(value, 0, value.length);
            return this;
        }

        Record bytes(Record value) {
            return bytes(value.toByteArray());
        }
    }

    /** On the PC: archive, folder to create. */
    public static void main(String[] args) throws IOException {
        int[] shown = {-1};
        Progress progress = done -> {
            int percent = (int) (done * 10) * 10;
            if (percent != shown[0]) System.out.println((shown[0] = percent) + " %");
        };
        try (java.io.FileInputStream in = new java.io.FileInputStream(args[0])) {
            if (!verify(in.getChannel(), progress)) {
                System.err.println("Not the Forza Horizon XE mod v1.2 BETA .7z");
                System.exit(1);
            }
            install(in.getChannel(), new File(args[1]).getAbsoluteFile(), progress);
        }
    }
}
