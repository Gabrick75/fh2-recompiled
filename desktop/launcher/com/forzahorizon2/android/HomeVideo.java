package com.forzahorizon2.android;

import android.content.Context;
import android.view.TextureView;
import android.view.View;

import com.forzahorizon2.desktop.Folders;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/** The game's own title video behind the home page. home_video_jni.cpp decodes; this shows it in time with its sound. */
final class HomeVideo {
    static final String PATH = "media/ui/videos/PressStart.wmv";
    private static Boolean loaded;

    private final TextureView view;
    private final View layer;  // faded in with the first frame: the video and its veil
    private String path;
    private long offset, size;
    private boolean resumed;
    private volatile boolean sound;
    private Player player;

    HomeVideo(TextureView view, View layer) {
        this.view = view;
        this.layer = layer;
        layer.setAlpha(0f);
    }

    boolean setSource(Context context, boolean withSound) {
        close();
        sound = withSound;
        if (!load()) return false;
        File root = GameIso.gameDataRoot(context);
        if (root.isFile()) {
            long[] where = GameIso.find(root, PATH);
            if (where == null) return false;
            path = root.getPath();
            offset = where[0];
            size = where[1];
        } else {
            File file = new File(root, PATH);
            if (!file.isFile()) return false;
            path = file.getPath();
            offset = 0;
            size = file.length();
        }
        update();
        return true;
    }

    void setSound(boolean withSound) { sound = withSound; }

    void resume() {
        resumed = true;
        update();
    }

    void pause() {
        resumed = false;
        update();
    }

    void close() {
        path = null;
        update();
        view.setFrame(null);
        layer.animate().cancel();
        layer.setAlpha(0f);
    }

    private void update() {
        boolean play = path != null && resumed;
        if (play && player == null) {
            player = new Player(path, offset, size);
            player.start();
        } else if (!play && player != null) {
            player.stopped = true;
            player = null;
        }
    }

    private static boolean load() {
        if (loaded == null) {
            try {
                System.load(new File(Folders.install(), "libfh2_home_video.so").getAbsolutePath());
                loaded = true;
            } catch (UnsatisfiedLinkError e) {
                android.util.Log.w("FH2", "home video: " + e.getMessage());
                loaded = false;
            }
        }
        return loaded;
    }

    // One decoder per thread: the picture's or the sound's. nativeNext gives the next frame of its kind into the buffer
    // (pixels, or stereo 16-bit samples), its time in info[0] (ms) and its size in bytes; at the end 0, with the clip's
    // length in info[0].
    static native long nativeOpen(String path, long offset, long size, boolean picture, int[] format);
    static native int nativeNext(long handle, ByteBuffer out, long[] info);
    static native void nativeRewind(long handle);
    static native void nativeClose(long handle);

    /**
     * In the file the sound runs 2.3 to 3.5 s behind the picture, so each has its own thread and its own reading of the
     * file, on one clock that goes on from loop to loop.
     */
    private final class Player {
        private final String path;
        private final long offset, size;
        private volatile long start;
        volatile boolean stopped;

        Player(String path, long offset, long size) {
            this.path = path;
            this.offset = offset;
            this.size = size;
        }

        void start() {
            start = System.nanoTime() + 200000000L;  // time for both to open
            thread("home video", true).start();
            thread("home video sound", false).start();
        }

        private Thread thread(String name, boolean picture) {
            Thread thread = new Thread(() -> {
                int[] format = new int[3];  // width, height, sample rate
                long handle = nativeOpen(path, offset, size, picture, format);
                if (handle == 0) return;
                try {
                    if (picture) showPicture(handle, format[0], format[1]);
                    else playSound(handle, format[2]);
                } catch (InterruptedException e) {
                    // closing
                } finally {
                    nativeClose(handle);
                }
            }, name);
            thread.setDaemon(true);
            return thread;
        }

        private long now() { return (System.nanoTime() - start) / 1000000; }

        private void showPicture(long handle, int width, int height) throws InterruptedException {
            ByteBuffer pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
            IntBuffer rgb = pixels.asIntBuffer();
            BufferedImage[] images = new BufferedImage[3];
            for (int i = 0; i < 3; i++) images[i] = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            long[] info = new long[1];
            long epoch = 0;
            for (int n = 0; !stopped; ) {
                if (nativeNext(handle, pixels, info) == 0) {
                    if (n == 0) return;  // nothing in it: no endless rewinding
                    epoch += info[0];
                    nativeRewind(handle);
                    continue;
                }
                long wait = epoch + info[0] - now();
                if (wait < -100) continue;  // late: the next ones catch up
                if (wait > 0) Thread.sleep(wait);
                if (stopped) return;
                BufferedImage image = images[n % 3];
                rgb.get(0, ((DataBufferInt) image.getRaster().getDataBuffer()).getData());
                view.setFrame(image);
                if (n++ == 0) {
                    com.forzahorizon2.desktop.Host.post(() -> {
                        if (!stopped) layer.animate().alpha(1f).setDuration(600).start();
                    });
                }
            }
        }

        private void playSound(long handle, int rate) throws InterruptedException {
            if (rate <= 0) return;
            AudioFormat pcm = new AudioFormat(rate, 16, 2, true, false);
            try (SourceDataLine line = AudioSystem.getSourceDataLine(pcm)) {
                line.open(pcm, rate * 4 / 5);
                line.start();
                play(handle, rate, line);
            } catch (javax.sound.sampled.LineUnavailableException | IllegalArgumentException e) {
                android.util.Log.w("FH2", "home video sound: " + e);  // no sound card: the video plays silent
            }
        }

        private void play(long handle, int rate, SourceDataLine line) throws InterruptedException {
            ByteBuffer samples = ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
            byte[] block = new byte[1 << 20], silence = new byte[rate / 50 * 4];
            long[] info = new long[1];
            long epoch = 0;
            boolean any = false;
            while (!stopped) {
                int bytes = nativeNext(handle, samples, info);
                if (bytes == 0) {
                    if (!any) return;
                    epoch += info[0];
                    nativeRewind(handle);
                    continue;
                }
                any = true;
                long due = epoch + info[0];
                // What the line still holds is heard first: silence up to the block's time, or a block too late is dropped.
                while (!stopped && due - (now() + queued(line, rate)) > 40) line.write(silence, 0, silence.length);
                if (due - (now() + queued(line, rate)) < -150) continue;
                samples.get(0, block, 0, bytes);
                if (!sound) java.util.Arrays.fill(block, 0, bytes, (byte) 0);
                for (int at = 0; at < bytes && !stopped; ) at += line.write(block, at, Math.min(silence.length, bytes - at));
            }
            line.flush();
        }

        private long queued(SourceDataLine line, int rate) {
            return (line.getBufferSize() - line.available()) * 1000L / (rate * 4);
        }
    }
}
