package com.openggf.desktop;

import com.openggf.platform.HostWindow;

import java.util.List;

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
    public record OutputObservation(Monitor windowMonitor, int presentationCeilingHz, int placementRefreshHz) { }

    public interface Desktop {
        default void observeWindowed() { }
        Placement placement();
        Monitor monitor();
        default OutputObservation outputObservation() {
            Monitor known = monitor();
            return new OutputObservation(known, refresh(known), refresh(known));
        }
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
        var observation = desktop.outputObservation();
        Monitor monitor = observation.windowMonitor();
        if (changed || output.epoch() == 0 || !sameOutput(observed, monitor)
                || output.presentationCeilingHz() != observation.presentationCeilingHz()
                || output.placementRefreshHz() != observation.placementRefreshHz()) {
            output = new HostWindow.Output(output.epoch() + 1, refresh(monitor),
                    observation.presentationCeilingHz(), observation.placementRefreshHz());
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

    /** A preferred placement monitor is not evidence of a Wayland window's current output. */
    public static OutputObservation observeOutput(boolean wayland, Monitor attached, Monitor selected,
                                                  List<Monitor> connected) {
        Monitor known = attached != null ? attached : !wayland ? selected
                : connected.size() == 1 ? connected.getFirst() : null;
        int ceiling = known != null ? refresh(known)
                : connected.stream().mapToInt(DisplayWindowController::refresh).max().orElse(0);
        return new OutputObservation(known, ceiling, refresh(known != null ? known : selected));
    }

    private static int refresh(Monitor monitor) { return monitor == null ? 0 : Math.max(0, monitor.refreshRate()); }

    public static long overlap(int x, int y, int width, int height, Monitor monitor) {
        long w = Math.max(0L, Math.min((long) x + width, (long) monitor.x() + monitor.width())
                - Math.max(x, monitor.x()));
        long h = Math.max(0L, Math.min((long) y + height, (long) monitor.y() + monitor.height())
                - Math.max(y, monitor.y()));
        return w * h;
    }
}
