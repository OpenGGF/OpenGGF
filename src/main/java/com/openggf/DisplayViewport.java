package com.openggf;

/** Framebuffer-pixel viewport; both axes use the same scale so game pixels stay square. */
public final class DisplayViewport {
    private DisplayViewport() { }

    public record Bounds(int x, int y, int width, int height) { }

    public static Bounds fitEdgeToEdge(int width, int height, int nativeWidth, int nativeHeight, boolean integer) {
        if (integer) return fit(width, height, nativeWidth, nativeHeight, true);
        int w = Math.min(width, (int) ((long) height * nativeWidth / nativeHeight));
        int h = Math.min(height, (int) ((long) width * nativeHeight / nativeWidth));
        return new Bounds((width - w) / 2, (height - h) / 2, w, h);
    }

    static Bounds fit(int width, int height, int nativeWidth, int nativeHeight, boolean integer) {
        if (width <= 0 || height <= 0) return new Bounds(0, 0, 0, 0);
        double scale = Math.min((double) width / nativeWidth, (double) height / nativeHeight);
        // Small windows must downscale instead of clipping a minimum 1x viewport.
        if (integer && scale >= 1) scale = Math.floor(scale);
        int w = Math.max(1, (int) Math.floor(nativeWidth * scale));
        int h = Math.max(1, (int) Math.floor(nativeHeight * scale));
        return new Bounds((width - w) / 2, (height - h) / 2, w, h);
    }
}
