package com.openggf.desktop;

import com.openggf.platform.HostWindow;

/** Owns desktop mode transitions on the GLFW thread, retaining the normal window placement. */
public final class DisplayWindowController {
    public enum Mode {
        WINDOWED, BORDERLESS, FULLSCREEN;
        static Mode parse(String text) {
            try { return valueOf(text); }
            catch (IllegalArgumentException | NullPointerException ignored) { return WINDOWED; }
        }
    }
    public record Placement(int x, int y, int width, int height, boolean maximized) { }
    public record Monitor(long handle, int x, int y, int width, int height, int refreshRate) { }

    public interface Desktop {
        default void observeWindowed() { }
        Placement placement();
        Monitor monitor();
        void windowed(Placement placement);
        void fullscreen(Mode mode, Monitor monitor);
    }

    private final Desktop desktop;
    private Mode mode = Mode.WINDOWED;
    private Placement saved;
    // Each controller belongs to one window context; its first observation opens an epoch.
    private HostWindow.Output output = new HostWindow.Output(0, 0);
    private Monitor observed;

    public DisplayWindowController(Desktop desktop) { this.desktop = desktop; }
    public boolean isWindowed() { return mode == Mode.WINDOWED; }

    /** Latest output; re-applying an unchanged mode on the same monitor keeps its epoch. */
    public HostWindow.Output output() { return output; }

    public boolean apply(String setting) {
        boolean changed = applyMode(setting);
        Monitor monitor = desktop.monitor();
        if (changed || output.epoch() == 0 || !sameOutput(observed, monitor)) {
            output = new HostWindow.Output(output.epoch() + 1, monitor == null ? 0 : Math.max(0, monitor.refreshRate()));
        }
        observed = monitor;
        return changed;
    }

    private boolean applyMode(String setting) {
        if (mode == Mode.WINDOWED) desktop.observeWindowed();
        Mode requested = Mode.parse(setting);
        if (requested == mode) return false;
        if (requested == Mode.WINDOWED) {
            desktop.windowed(saved);
        } else {
            Monitor monitor = desktop.monitor();
            if (monitor == null) return false;
            if (mode == Mode.WINDOWED) saved = desktop.placement();
            desktop.fullscreen(requested, monitor);
        }
        mode = requested;
        return true;
    }

    private static boolean sameOutput(Monitor a, Monitor b) {
        return a == null ? b == null : b != null && a.handle() == b.handle() && a.refreshRate() == b.refreshRate();
    }


    public static long overlap(int x, int y, int width, int height, Monitor monitor) {
        long w = Math.max(0L, Math.min((long) x + width, (long) monitor.x() + monitor.width())
                - Math.max(x, monitor.x()));
        long h = Math.max(0L, Math.min((long) y + height, (long) monitor.y() + monitor.height())
                - Math.max(y, monitor.y()));
        return w * h;
    }
}
