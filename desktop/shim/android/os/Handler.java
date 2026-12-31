package android.os;

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;

import javax.swing.SwingUtilities;
import javax.swing.Timer;

public class Handler {
    private static final class Pending {
        Runnable action;
        Timer timer;
        volatile boolean cancelled;
    }

    private final ConcurrentLinkedQueue<Pending> pending = new ConcurrentLinkedQueue<>();

    public Handler(Looper looper) {}

    public boolean post(Runnable action) { return postDelayed(action, 0); }

    public boolean postDelayed(Runnable action, long ms) {
        Pending p = new Pending();
        p.action = action;
        pending.add(p);
        Runnable run = () -> {
            pending.remove(p);
            if (!p.cancelled) action.run();
        };
        if (ms <= 0) {
            SwingUtilities.invokeLater(run);
        } else {
            p.timer = new Timer((int) Math.min(ms, Integer.MAX_VALUE), e -> run.run());
            p.timer.setRepeats(false);
            p.timer.start();
        }
        return true;
    }

    public void removeCallbacks(Runnable action) {
        for (Iterator<Pending> i = pending.iterator(); i.hasNext(); ) {
            Pending p = i.next();
            if (p.action != action) continue;
            p.cancelled = true;
            if (p.timer != null) p.timer.stop();
            i.remove();
        }
    }
}
