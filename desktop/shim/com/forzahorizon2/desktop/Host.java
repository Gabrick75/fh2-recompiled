package com.forzahorizon2.desktop;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListPopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.material.slider.Slider;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * What Android's window manager does for the launcher, in one Swing window: the activities, the dialogs over them, the
 * pointer and the keyboard, the animations' clock.
 *
 * The views always see a phone's screen, 411 dp high at a fixed density; the window shows it scaled to its size. So
 * the launcher looks the same in any window, and changing its size rebuilds nothing.
 */
public final class Host {
    private static final float DENSITY = 2.625f, HEIGHT_DP = 411, LEAST_WIDTH_DP = 720;

    private static JFrame frame;
    private static Surface surface;
    private static final List<Activity> activities = new ArrayList<>();
    private static final List<Integer> requests = new ArrayList<>();
    private static final List<AlertDialog> dialogs = new ArrayList<>();
    private static ListPopupWindow popup;
    private static View popupView;
    private static float scale = 1;
    private static final DisplayMetrics metrics = new DisplayMetrics();
    private static boolean dirty = true;

    private static final List<BiConsumer<Long, Runnable>> animations = new ArrayList<>();
    private static Timer clock;
    private static View pressed, focused;
    private static ScrollView dragged;
    private static float downX, downY, lastY;
    private static boolean scrolling;

    private static String toast;
    private static long toastUntil;

    static {
        metrics.density = DENSITY;
        resize(1280, 720);
    }

    private Host() {
    }

    // ---- The window ------------------------------------------------------------------------------------------------

    static void open(Activity main, Intent intent) {
        Rectangle room = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int width = Math.min(1280, room.width * 9 / 10);
        int height = Math.min(width * 9 / 16, room.height * 9 / 10);
        frame = new JFrame("Forza Horizon 2 Recompiled");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) { quit(); }
            @Override
            public void windowIconified(java.awt.event.WindowEvent e) { if (top() != null) top().pause(); }
            @Override
            public void windowDeiconified(java.awt.event.WindowEvent e) { if (top() != null) top().resume(); }
        });
        surface = new Surface();
        surface.setPreferredSize(new Dimension(width, height));
        frame.setContentPane(surface);
        frame.setMinimumSize(new Dimension(800, 480));
        frame.setBackground(new java.awt.Color(0xFF09090B));
        try (java.io.InputStream in = Host.class.getResourceAsStream("/res/mipmap/ic_logo.png")) {
            if (in != null) frame.setIconImage(javax.imageio.ImageIO.read(in));
        } catch (java.io.IOException e) {
            Log.w("FH2", "icon", e);
        }
        frame.pack();
        frame.setLocation(room.x + (room.width - frame.getWidth()) / 2, room.y + (room.height - frame.getHeight()) / 2);
        resize(width, height);
        begin(main, intent, -1, null);
        frame.setVisible(true);
        surface.requestFocusInWindow();
    }

    static JFrame window() { return frame; }

    /** The launcher steps aside while the game has the screen. */
    public static void setVisible(boolean visible) {
        if (frame == null) return;
        frame.setVisible(visible);
        if (!visible) return;
        frame.toFront();
        surface.requestFocusInWindow();
    }

    private static void quit() {
        while (!activities.isEmpty()) end(top());
        frame.dispose();
        System.exit(0);
    }

    public static DisplayMetrics metrics() { return metrics; }

    static void resize(int width, int height) {
        scale = Math.max(0.05f, Math.min(height / (HEIGHT_DP * DENSITY), width / (LEAST_WIDTH_DP * DENSITY)));
        metrics.widthPixels = Math.round(width / scale);
        metrics.heightPixels = Math.round(height / scale);
        requestLayout();
    }

    // The home page's video changes 30 times a second and what is over it almost never: that is kept in an image with a
    // hole where the video goes, and a new frame only draws the two.
    private static java.awt.image.BufferedImage over;
    private static volatile boolean overStale = true;
    private static boolean cutting;
    private static android.view.TextureView video;

    public static void videoFrame() {
        if (surface != null) surface.repaint();
    }

    /** While the kept image is drawn: leaves the video's place empty, unless it is fading in. */
    public static boolean videoHole(android.view.TextureView view, Canvas canvas) {
        if (!cutting || !canvas.isOpaque()) return false;
        Graphics2D g = canvas.awt();
        g.setComposite(java.awt.AlphaComposite.Clear);
        g.fillRect(0, 0, view.getWidth(), view.getHeight());
        video = view;
        return true;
    }

    public static void invalidate() {
        overStale = true;
        if (surface != null) surface.repaint();
    }

    public static void requestLayout() {
        dirty = true;
        invalidate();
    }

    public static void post(Runnable action) { SwingUtilities.invokeLater(action); }

    public static String clipboard() {
        try {
            return (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- Activities ------------------------------------------------------------------------------------------------

    private static Activity top() { return activities.isEmpty() ? null : activities.get(activities.size() - 1); }

    static void begin(Activity activity, Intent intent, int request, Bundle state) {
        activities.add(activity);
        requests.add(request);
        activity.begin(intent, state);
    }

    public static void start(Activity from, Intent intent, int request) {
        Class<?> target = intent.target();
        if (target != null) {
            Activity next;
            try {
                java.lang.reflect.Constructor<?> constructor = target.getDeclaredConstructor();
                constructor.setAccessible(true);
                next = (Activity) constructor.newInstance();
            } catch (ReflectiveOperationException e) {
                throw new ActivityNotFoundException(target.getName());
            }
            if (top() != null) top().pause();
            begin(next, intent, request, null);
            return;
        }
        String action = String.valueOf(intent.getAction());
        switch (action) {
            case Intent.ACTION_VIEW:
                if (!Pickers.open(intent.getData().toString())) throw new ActivityNotFoundException("xdg-open");
                return;
            case Intent.ACTION_OPEN_DOCUMENT:
            case Intent.ACTION_OPEN_DOCUMENT_TREE:
            case Intent.ACTION_CREATE_DOCUMENT:
                Thread picker = new Thread(() -> {
                    android.net.Uri uri = Pickers.pick(intent);
                    post(() -> {
                        if (from.isDestroyed()) return;
                        from.answered(request, uri == null ? Activity.RESULT_CANCELED : Activity.RESULT_OK,
                                uri == null ? null : new Intent().setData(uri));
                    });
                }, "picker");
                picker.setDaemon(true);
                picker.start();
                return;
            default:
                throw new ActivityNotFoundException(action);
        }
    }

    public static void finished(Activity activity) {
        int index = activities.indexOf(activity);
        if (index < 0) return;
        int request = requests.get(index);
        end(activity);
        Activity next = top();
        if (next == null) {
            quit();
            return;
        }
        if (request >= 0) next.answered(request, activity.result, activity.resultData);
        next.resume();
        requestLayout();
    }

    private static void end(Activity activity) {
        int index = activities.indexOf(activity);
        activities.remove(index);
        requests.remove(index);
        activity.pause();
        activity.end();
    }

    /** The same activity from the start, as Android does for a change of language. */
    public static void recreate(Activity activity) {
        int index = activities.indexOf(activity);
        if (index < 0) return;
        Bundle state = activity.save();
        activity.pause();
        activity.end();
        clearPointer();
        dialogs.clear();
        popup(null, null);
        try {
            java.lang.reflect.Constructor<?> constructor = activity.getClass().getDeclaredConstructor();
            constructor.setAccessible(true);
            Activity fresh = (Activity) constructor.newInstance();
            activities.set(index, fresh);
            fresh.begin(activity.getIntent(), state);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        requestLayout();
    }

    // ---- What is over them -----------------------------------------------------------------------------------------

    public static void show(AlertDialog dialog) {
        clearPointer();
        dialogs.add(dialog);
        requestLayout();
    }

    public static void hide(AlertDialog dialog) {
        clearPointer();
        dialogs.remove(dialog);
        requestLayout();
    }

    public static void popup(ListPopupWindow window, View view) {
        clearPointer();
        popup = window;
        popupView = view;
        requestLayout();
    }

    public static void toast(String text, int ms) {
        toast = text;
        toastUntil = System.nanoTime() + ms * 1000000L;
        invalidate();
        if (surface == null) return;
        Timer gone = new Timer(ms + 20, e -> invalidate());
        gone.setRepeats(false);
        gone.start();
    }

    /** The views that get the pointer and the keys: the list, the last dialog, or the activity. */
    private static View topView() {
        if (popupView != null) return popupView;
        if (!dialogs.isEmpty()) return dialogs.get(dialogs.size() - 1).view();
        for (int i = activities.size() - 1; i >= 0; i--) {
            if (activities.get(i).contentView() != null) return activities.get(i).contentView();
        }
        return null;
    }

    private static View page() {
        for (int i = activities.size() - 1; i >= 0; i--) {
            if (activities.get(i).contentView() != null) return activities.get(i).contentView();
        }
        return null;
    }

    public static boolean isRoot(View view) {
        if (view == popupView || view == page()) return true;
        for (AlertDialog dialog : dialogs) if (dialog.view() == view) return true;
        return false;
    }

    // ---- Layout and drawing ----------------------------------------------------------------------------------------

    private static int dp(float value) { return Math.round(value * DENSITY); }

    public static void layoutNow() {
        for (int pass = 0; dirty && pass < 4; pass++) {
            dirty = false;
            int w = metrics.widthPixels, h = metrics.heightPixels;
            View page = page();
            if (page != null) {
                page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                page.layout(0, 0, w, h);
            }
            for (AlertDialog dialog : dialogs) {
                View view = dialog.view();
                int width = dialog.getWindow().width;
                if (width <= 0) width = Math.min(dp(540), w - dp(48));
                dialog.measure(width, h - dp(32));
                int height = view.getMeasuredHeight();
                view.layout((w - width) / 2, (h - height) / 2, (w - width) / 2 + width, (h - height) / 2 + height);
            }
            if (popup != null) {
                View anchor = popup.anchor();
                float[] at = anchor.locationInWindow();
                int width = popup.width(), gap = dp(8);
                int below = h - gap - (int) at[1] - anchor.getHeight(), above = (int) at[1] - gap;
                popupView.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Math.max(below, above), View.MeasureSpec.AT_MOST));
                int height = popupView.getMeasuredHeight();
                int x = popup.atEnd() ? (int) at[0] + anchor.getWidth() - width : (int) at[0];
                x = Math.max(gap, Math.min(w - gap - width, x));
                int y = height <= below ? (int) at[1] + anchor.getHeight() : (int) at[1] - height;
                popupView.layout(x, y, x + width, y + height);
            }
        }
    }

    static void render(Graphics2D g, int width, int height) {
        if (overStale || video == null || over == null || over.getWidth() != width || over.getHeight() != height) {
            overStale = false;
            video = null;
            if (over == null || over.getWidth() != width || over.getHeight() != height) {
                over = surface != null && surface.getGraphicsConfiguration() != null
                        ? surface.getGraphicsConfiguration().createCompatibleImage(width, height, java.awt.Transparency.TRANSLUCENT)
                        : new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB_PRE);
            }
            Graphics2D kept = over.createGraphics();
            cutting = true;
            draw(kept);
            cutting = false;
            kept.dispose();
        }
        if (video != null) {
            Graphics2D under = (Graphics2D) g.create();
            under.scale(scale, scale);
            under.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            video.drawFrame(new Canvas(under));  // it fills the window, from its corner
            under.dispose();
        }
        g.drawImage(over, 0, 0, null);
    }

    private static void draw(Graphics2D g) {
        layoutNow();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.scale(scale, scale);
        int w = metrics.widthPixels, h = metrics.heightPixels;
        View page = page();
        if (page != null) page.draw(new Canvas(g));
        for (AlertDialog dialog : dialogs) {
            g.setComposite(java.awt.AlphaComposite.SrcOver);
            g.setColor(new java.awt.Color(0, 0, 0, 153));
            g.fillRect(0, 0, w + 1, h + 1);
            dialog.view().draw(new Canvas(g));
        }
        if (popupView != null) popupView.draw(new Canvas(g));
        if (toast != null && System.nanoTime() < toastUntil) drawToast(g, w, h);
    }

    private static void drawToast(Graphics2D g, int w, int h) {
        TextView text = new TextView(Context.application());
        text.setText(toast);
        text.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        text.setTextColor(0xFFF2F2F5);
        text.setPadding(dp(20), dp(11), dp(20), dp(11));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xF2303036);
        shape.setCornerRadius(dp(22));
        text.setBackground(shape);
        text.measure(View.MeasureSpec.makeMeasureSpec(Math.min(dp(520), w - dp(48)), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int tw = text.getMeasuredWidth(), th = text.getMeasuredHeight();
        text.layout((w - tw) / 2, h - dp(28) - th, (w - tw) / 2 + tw, h - dp(28));
        text.draw(new Canvas(g));
        dirty = false;  // the toast's own view asked for a layout; the page's is unchanged
    }

    /** Called on every tick with the time, until it calls the other. */
    public static void animate(BiConsumer<Long, Runnable> run) {
        if (!SwingUtilities.isEventDispatchThread()) {
            post(() -> animate(run));
            return;
        }
        animations.add(run);
        if (clock == null) clock = new Timer(12, e -> tick());
        clock.setCoalesce(true);
        clock.start();
    }

    static void tick() {
        long now = System.nanoTime();
        for (BiConsumer<Long, Runnable> run : new ArrayList<>(animations)) run.accept(now, () -> animations.remove(run));
        if (animations.isEmpty()) clock.stop();
    }

    // ---- Pointer ---------------------------------------------------------------------------------------------------

    private static View hit(View view, float x, float y) {
        if (view.getVisibility() != View.VISIBLE) return null;
        x -= view.getLeft() + view.getTranslationX();
        y -= view.getTop() + view.getTranslationY();
        if (x < 0 || y < 0 || x >= view.getWidth() || y >= view.getHeight()) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View found = hit(group.getChildAt(i), x, y + group.scrollOffset());
                if (found != null) return found;
            }
        }
        return view.isInteractive() ? view : null;
    }

    private static ScrollView scrollAt(View view, float x, float y) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        x -= view.getLeft();
        y -= view.getTop();
        if (x < 0 || y < 0 || x >= view.getWidth() || y >= view.getHeight() || !(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            ScrollView found = scrollAt(group.getChildAt(i), x, y + group.scrollOffset());
            if (found != null) return found;
        }
        return view instanceof ScrollView && ((ScrollView) view).canScroll() ? (ScrollView) view : null;
    }

    private static void send(View view, int action, float x, float y) {
        float[] at = view.locationInWindow();
        view.pointer(action, x - at[0], y - at[1]);
    }

    private static void clearPointer() {
        View was = pressed;
        pressed = null;
        dragged = null;
        if (was != null) {
            was.setPressed(false);
            was.pointer(MotionEvent.ACTION_CANCEL, 0, 0);
        }
        if (focused != null) focus(null);
    }

    static void down(float x, float y) {
        layoutNow();
        View root = topView();
        if (root == null) return;
        boolean inside = x >= root.getLeft() && y >= root.getTop() && x < root.getLeft() + root.getWidth()
                && y < root.getTop() + root.getHeight();
        if (!inside) {
            if (popupView != null) popup(null, null);
            else if (!dialogs.isEmpty()) dialogs.get(dialogs.size() - 1).cancel();
            return;
        }
        View target = hit(root, x, y);
        if (focused != null && focused != target) focus(null);
        dragged = scrollAt(root, x, y);
        scrolling = false;
        downX = x;
        downY = lastY = y;
        if (target == null || !target.isEnabled()) return;
        pressed = target;
        target.setPressed(true);
        send(target, MotionEvent.ACTION_DOWN, x, y);
    }

    static void move(float x, float y) {
        if (!scrolling && dragged != null && Math.abs(y - downY) > dp(8) && (pressed == null || pressed.letsPageScroll())) {
            scrolling = true;
            if (pressed != null) {
                pressed.setPressed(false);
                send(pressed, MotionEvent.ACTION_CANCEL, x, y);
                pressed = null;
            }
        }
        if (scrolling) dragged.scrollTo(0, dragged.getScrollY() - Math.round(y - lastY));
        else if (pressed != null) send(pressed, MotionEvent.ACTION_MOVE, x, y);
        lastY = y;
    }

    static void up(float x, float y) {
        View target = pressed;
        pressed = null;
        dragged = null;
        if (target == null) return;
        target.setPressed(false);
        send(target, MotionEvent.ACTION_UP, x, y);
        View root = topView();
        if (root != null && hit(root, x, y) == target) target.performClick();
    }

    static void wheel(float x, float y, float notches) {
        layoutNow();
        ScrollView scroll = scrollAt(topView(), x, y);
        if (scroll != null) scroll.glideBy(notches * dp(64));
    }

    // ---- Keyboard --------------------------------------------------------------------------------------------------

    public static void focus(View view) {
        if (focused == view) return;
        if (focused != null) focused.setFocused(false);
        focused = view;
        if (view == null) return;
        view.setFocused(true);
        if (view instanceof EditText && surface != null) blink(view);
        float[] at = view.locationInWindow();
        for (View v = view; v != null; v = (View) v.getParent()) {
            if (!(v instanceof ScrollView)) continue;
            ScrollView scroll = (ScrollView) v;
            int top = Math.round(at[1] - scroll.locationInWindow()[1]) + scroll.getScrollY();
            scroll.reveal(top, top + view.getHeight());
            break;
        }
    }

    private static void blink(View field) {
        Timer caret = new Timer(265, null);
        caret.addActionListener(e -> {
            if (focused != field) caret.stop();
            invalidate();
        });
        caret.start();
    }

    private static void collect(View view, List<View> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view.isInteractive() && view.isEnabled() && view.getWidth() > 0) out.add(view);
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) collect(((ViewGroup) view).getChildAt(i), out);
        }
    }

    private static void next(int direction) {
        List<View> all = new ArrayList<>();
        if (topView() != null) collect(topView(), all);
        if (all.isEmpty()) return;
        int at = all.indexOf(focused);
        focus(all.get(at < 0 ? direction > 0 ? 0 : all.size() - 1 : (at + direction + all.size()) % all.size()));
    }

    // The nearest one that way: the distance along the arrow, plus what it strays sideways twice over.
    private static void towards(int dx, int dy) {
        if (focused == null) {
            next(1);
            return;
        }
        List<View> all = new ArrayList<>();
        collect(topView(), all);
        float[] from = focused.locationInWindow();
        View best = null;
        float least = Float.MAX_VALUE;
        for (View view : all) {
            if (view == focused) continue;
            float[] at = view.locationInWindow();
            float along, aside;
            if (dx != 0) {
                along = dx > 0 ? at[0] - (from[0] + focused.getWidth()) : from[0] - (at[0] + view.getWidth());
                aside = gap(from[1], focused.getHeight(), at[1], view.getHeight());
            } else {
                along = dy > 0 ? at[1] - (from[1] + focused.getHeight()) : from[1] - (at[1] + view.getHeight());
                aside = gap(from[0], focused.getWidth(), at[0], view.getWidth());
            }
            if (along < -dp(4)) continue;
            float cost = Math.max(0, along) + 2 * aside;
            if (cost < least) {
                least = cost;
                best = view;
            }
        }
        if (best != null) focus(best);
    }

    private static float gap(float a, float sizeA, float b, float sizeB) {
        return Math.max(0, Math.max(b - (a + sizeA), a - (b + sizeB)));
    }

    static boolean key(KeyEvent event) {
        layoutNow();
        if (focused instanceof EditText && ((EditText) focused).key(event)) return true;
        switch (event.getKeyCode()) {
            case KeyEvent.VK_ESCAPE:
                if (popupView != null) popup(null, null);
                else if (!dialogs.isEmpty()) dialogs.get(dialogs.size() - 1).cancel();
                else focus(null);
                return true;
            case KeyEvent.VK_TAB: next(event.isShiftDown() ? -1 : 1); return true;
            case KeyEvent.VK_DOWN: towards(0, 1); return true;
            case KeyEvent.VK_UP: towards(0, -1); return true;
            case KeyEvent.VK_LEFT:
            case KeyEvent.VK_RIGHT: {
                int way = event.getKeyCode() == KeyEvent.VK_RIGHT ? 1 : -1;
                if (focused instanceof Slider) ((Slider) focused).nudge(way);
                else towards(way, 0);
                return true;
            }
            case KeyEvent.VK_PAGE_DOWN:
            case KeyEvent.VK_PAGE_UP:
                wheel(metrics.widthPixels * 0.7f, metrics.heightPixels / 2f,
                        event.getKeyCode() == KeyEvent.VK_PAGE_DOWN ? 4 : -4);
                return true;
            case KeyEvent.VK_SPACE:
                if (focused instanceof EditText) return false;
            case KeyEvent.VK_ENTER:
                if (focused != null && !(focused instanceof EditText)) focused.performClick();
                return true;
            case KeyEvent.VK_F11:
                if (frame == null) return false;
                frame.setExtendedState(frame.getExtendedState() ^ java.awt.Frame.MAXIMIZED_BOTH);
                return true;
            default: return false;
        }
    }

    private static final class Surface extends JComponent {
        private float device = 1;  // the screen's own scaling: the views draw on its real pixels

        Surface() {
            setFocusTraversalKeysEnabled(false);
            setFocusable(true);
            setOpaque(true);
            setDoubleBuffered(true);
            enableEvents(MouseEvent.MOUSE_EVENT_MASK | MouseEvent.MOUSE_MOTION_EVENT_MASK
                    | MouseEvent.MOUSE_WHEEL_EVENT_MASK | KeyEvent.KEY_EVENT_MASK);
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override
                public void componentResized(java.awt.event.ComponentEvent e) { fit(); }
            });
        }

        private void fit() {
            Host.resize(Math.max(1, Math.round(getWidth() * device)), Math.max(1, Math.round(getHeight() * device)));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            AffineTransform at = g.getTransform();
            float now = (float) at.getScaleX();
            if (Math.abs(now - device) > 0.001f) {
                device = now;
                fit();
            }
            g.scale(1 / at.getScaleX(), 1 / at.getScaleY());
            Host.render(g, Math.round(getWidth() * device), Math.round(getHeight() * device));
            g.dispose();
        }

        private float at(int position) { return position * device / scale; }

        @Override
        protected void processMouseEvent(MouseEvent e) {
            if (e.getButton() == MouseEvent.BUTTON1) {
                if (e.getID() == MouseEvent.MOUSE_PRESSED) {
                    requestFocusInWindow();
                    Host.down(at(e.getX()), at(e.getY()));
                } else if (e.getID() == MouseEvent.MOUSE_RELEASED) {
                    Host.up(at(e.getX()), at(e.getY()));
                }
            }
            super.processMouseEvent(e);
        }

        @Override
        protected void processMouseMotionEvent(MouseEvent e) {
            float x = at(e.getX()), y = at(e.getY());
            if (e.getID() == MouseEvent.MOUSE_DRAGGED) {
                Host.move(x, y);
            } else {
                View root = topView(), over = root == null ? null : hit(root, x, y);
                boolean hand = over != null && over.isEnabled();
                setCursor(Cursor.getPredefinedCursor(hand ? over instanceof EditText ? Cursor.TEXT_CURSOR
                        : Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
            super.processMouseMotionEvent(e);
        }

        @Override
        protected void processMouseWheelEvent(MouseWheelEvent e) {
            Host.wheel(at(e.getX()), at(e.getY()), (float) e.getPreciseWheelRotation());
        }

        @Override
        protected void processKeyEvent(KeyEvent e) {
            if (e.getID() == KeyEvent.KEY_PRESSED && Host.key(e)) {
                e.consume();
            } else if (e.getID() == KeyEvent.KEY_TYPED && focused instanceof EditText && !e.isControlDown()
                    && e.getKeyChar() >= ' ' && e.getKeyChar() != 127 && e.getKeyChar() != KeyEvent.CHAR_UNDEFINED) {
                ((EditText) focused).type(String.valueOf(e.getKeyChar()));
                e.consume();
            }
            super.processKeyEvent(e);
        }
    }
}
