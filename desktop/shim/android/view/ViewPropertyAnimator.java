package android.view;

import java.util.function.BiConsumer;

/** One running animation per view, as Android's: what is set before start() goes together. */
public class ViewPropertyAnimator {
    private static final int ALPHA = 0, SCALE_X = 1, SCALE_Y = 2, X = 3, Y = 4;

    private final View view;
    private final Float[] targets = new Float[5];
    private long duration = 300;
    private android.animation.TimeInterpolator interpolator;
    private final java.util.List<Run> runs = new java.util.ArrayList<>();

    private final class Run implements BiConsumer<Long, Runnable> {
        final Float[] from = new Float[5], to = new Float[5];
        final long start = System.nanoTime(), length = Math.max(1, duration);
        final android.animation.TimeInterpolator curve = interpolator;

        @Override
        public void accept(Long now, Runnable finished) {
            float at = Math.min(1f, (now - start) / 1e6f / length);
            float eased = curve != null ? curve.getInterpolation(at) : (float) (Math.cos((at + 1) * Math.PI) / 2 + 0.5);
            boolean any = false;
            for (int i = 0; i < 5; i++) {
                if (to[i] == null) continue;
                any = true;
                set(i, from[i] + (to[i] - from[i]) * eased);
            }
            com.forzahorizon2.desktop.Host.invalidate();
            if (at >= 1f || !any) {
                runs.remove(this);
                finished.run();
            }
        }
    }

    ViewPropertyAnimator(View view) {
        this.view = view;
    }

    public ViewPropertyAnimator alpha(float value) { return target(ALPHA, value); }
    public ViewPropertyAnimator scaleX(float value) { return target(SCALE_X, value); }
    public ViewPropertyAnimator scaleY(float value) { return target(SCALE_Y, value); }
    public ViewPropertyAnimator translationX(float value) { return target(X, value); }
    public ViewPropertyAnimator translationY(float value) { return target(Y, value); }

    private ViewPropertyAnimator target(int which, float value) {
        targets[which] = value;
        return this;
    }

    public ViewPropertyAnimator setDuration(long ms) {
        duration = ms;
        return this;
    }

    public ViewPropertyAnimator setInterpolator(android.animation.TimeInterpolator interpolator) {
        this.interpolator = interpolator;
        return this;
    }

    public void start() {
        Run run = new Run();
        for (int i = 0; i < 5; i++) {
            if (targets[i] == null) continue;
            for (Run other : runs) other.to[i] = null;
            run.from[i] = get(i);
            run.to[i] = targets[i];
            targets[i] = null;
        }
        runs.add(run);
        com.forzahorizon2.desktop.Host.animate(run);
    }

    public void cancel() {
        for (Run run : runs) java.util.Arrays.fill(run.to, null);
        java.util.Arrays.fill(targets, null);
    }

    private float get(int which) {
        switch (which) {
            case ALPHA: return view.alpha;
            case SCALE_X: return view.scaleX;
            case SCALE_Y: return view.scaleY;
            case X: return view.translationX;
            default: return view.translationY;
        }
    }

    private void set(int which, float value) {
        switch (which) {
            case ALPHA: view.alpha = value; break;
            case SCALE_X: view.scaleX = value; break;
            case SCALE_Y: view.scaleY = value; break;
            case X: view.translationX = value; break;
            default: view.translationY = value;
        }
    }
}
