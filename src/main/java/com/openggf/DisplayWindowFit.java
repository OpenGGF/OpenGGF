package com.openggf;

import com.openggf.platform.HostWindow;

import java.util.logging.Logger;

/**
 * Fits the window to the display aspect when a launch changes it (a launch profile's aspect,
 * or a module's {@code requiredDisplayAspect}, such as a mod that is laid out for 16:9).
 * Without this the window kept the size the previous aspect gave it and the new picture was
 * letterboxed inside it. A windowed window keeps its height, in whole multiples of the
 * display's pixel height, and takes the width the aspect needs, within the monitor; fullscreen
 * and maximised windows, and players who turned window autosize off, are left alone.
 */
final class DisplayWindowFit {
    private static final Logger LOG = Logger.getLogger(DisplayWindowFit.class.getName());

    private DisplayWindowFit() {
    }

    /**
     * The window size, in screen coordinates, for a {@code pixelWidth x pixelHeight} display
     * in a window now {@code windowWidth x windowHeight}: the nearest whole scale to the
     * current height, at least 1 and no more than fits a {@code monitorWidth x monitorHeight}
     * monitor (unknown when either is 0 or less).
     */
    static int[] fit(int windowWidth, int windowHeight, int pixelWidth, int pixelHeight, int monitorWidth,
            int monitorHeight) {
        int scale = Math.max(1, Math.round(windowHeight / (float) pixelHeight));
        if (monitorWidth > 0 && monitorHeight > 0) {
            scale = Math.min(scale, Math.max(1, Math.min(monitorWidth / pixelWidth, monitorHeight / pixelHeight)));
        }
        return new int[] {pixelWidth * scale, pixelHeight * scale};
    }

    /** Resizes {@code window} for a {@code pixelWidth x pixelHeight} display; returns true when it asked for a new size. */
    static boolean apply(HostWindow window, boolean autosize, int pixelWidth, int pixelHeight) {
        if (window == null || !autosize || pixelWidth <= 0 || pixelHeight <= 0 || window.maximized()) return false;
        var size = window.size();
        var framebuffer = window.framebufferSize();
        if (size.width() <= 0 || size.height() <= 0 || framebuffer.width() <= 0 || framebuffer.height() <= 0) return false;
        double dpiX = (double) framebuffer.width() / size.width();
        double dpiY = (double) framebuffer.height() / size.height();
        var available = window.availableSize();
        int[] pixels = fit(framebuffer.width(), framebuffer.height(), pixelWidth, pixelHeight,
                (int) (available.width() * dpiX), (int) (available.height() * dpiY));
        int width = (int) Math.round(pixels[0] / dpiX), height = (int) Math.round(pixels[1] / dpiY);
        if (width == size.width() && height == size.height()) return false;
        LOG.info("Window " + size.width() + "x" + size.height() + " -> " + width + "x" + height
                + " for the " + pixelWidth + "x" + pixelHeight + " display");
        window.resize(width, height);
        return true;
    }
}
