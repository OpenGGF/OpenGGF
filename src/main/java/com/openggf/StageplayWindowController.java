package com.openggf;

import com.openggf.platform.HostWindow;

/** Temporary authoring-window policy; it never changes gameplay or persisted display settings. */
final class StageplayWindowController {
    record Size(int width, int height) { }
    record Fit(Size minimum, Size requested) { }

    interface Window {
        Size size();
        Size available();
        boolean maximized();
        void limits(int minimumWidth, int minimumHeight);
        void aspect(int numerator, int denominator);
        void resize(Size size);
    }

    private final Window window;
    private Size previous;

    StageplayWindowController(HostWindow host) {
        this(new Window() {
            public Size size() { var size = host.size(); return new Size(size.width(), size.height()); }
            public Size available() {
                var size = host.availableClientSize();
                return new Size(size.width(), size.height());
            }
            public boolean maximized() { return host.maximized(); }
            public void limits(int width, int height) { host.sizeLimits(width, height); }
            public void aspect(int numerator, int denominator) { host.aspectRatio(numerator, denominator); }
            public void resize(Size size) { host.resize(size.width(), size.height()); }
        });
    }
    StageplayWindowController(Window window) { this.window = window; }

    /** Fullscreen/borderless modes retain their monitor dimensions. */
    void sync(boolean authoring, boolean windowed) {
        boolean requested = authoring && windowed && !window.maximized();
        if (requested && previous == null) {
            previous = window.size();
            Fit fit = fit(previous, window.available());
            window.limits(fit.minimum().width(), fit.minimum().height());
            window.aspect(16, 9);
            if (!fit.requested().equals(previous)) window.resize(fit.requested());
        } else if (!requested && previous != null) {
            // This is the only size/aspect constraint owner; the game's prior policy is unrestricted.
            window.limits(-1, -1);
            window.aspect(-1, -1);
            if (windowed && !window.maximized()) window.resize(previous);
            previous = null;
        }
    }

    /** Screen-coordinate 16:9 size, reduced only when the monitor cannot hold 1280x720. */
    static Fit fit(Size current, Size available) {
        int capacity = available.width() > 0 && available.height() > 0
                ? Math.max(1, Math.min(available.width()/16, available.height()/9)) : Integer.MAX_VALUE;
        int minimum = Math.min(80, capacity);
        int requested = Math.min(capacity, Math.max(minimum,
                Math.max((Math.max(1,current.width())+15)/16, (Math.max(1,current.height())+8)/9)));
        return new Fit(new Size(minimum*16, minimum*9), new Size(requested*16, requested*9));
    }

}
