package com.openggf;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.platform.HostWindow;

/** Framebuffer-pixel viewport; both axes use the same scale so game pixels stay square. */
public final class DisplayViewport {
    private static final int[] WIDE_MENU_WIDTHS = {
            WidescreenAspect.WIDE_16_9.pixelWidth(),
            WidescreenAspect.WIDE_16_10.pixelWidth(),
            WidescreenAspect.NATIVE_4_3.pixelWidth()
    };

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

    /**
     * Fits the picture inside the safe area, then centres it on the full display while clamping
     * to the safe-area edges so asymmetric cutouts/gestures never push a centred picture off-centre.
     */
    static Bounds fitInSafeArea(int width, int height, HostWindow.Insets safe,
                                int nativeWidth, int nativeHeight, boolean integer, boolean edgeToEdge) {
        if (width <= 0 || height <= 0) return new Bounds(0, 0, 0, 0);
        HostWindow.Insets insets = safe == null ? HostWindow.Insets.NONE : safe;
        int availableWidth = Math.max(1, width - insets.left() - insets.right());
        int availableHeight = Math.max(1, height - insets.top() - insets.bottom());
        Bounds inner = edgeToEdge
                ? fitEdgeToEdge(availableWidth, availableHeight, nativeWidth, nativeHeight, integer)
                : fit(availableWidth, availableHeight, nativeWidth, nativeHeight, integer);
        int minX = insets.left();
        int maxX = Math.max(minX, width - insets.right() - inner.width());
        int x = Math.clamp((width - inner.width()) / 2, minX, maxX);
        int minY = insets.bottom();
        int maxY = Math.max(minY, height - insets.top() - inner.height());
        int y = Math.clamp((height - inner.height()) / 2, minY, maxY);
        return new Bounds(x, y, inner.width(), inner.height());
    }

    /**
     * Picks the widest host-menu logical width (up to 16:9) that fits the usable safe area
     * without shrinking height, while preserving any wider configured aspect.
     */
    static int menuLogicalWidth(int width, int height, HostWindow.Insets safe, int configuredWidth, int nativeHeight) {
        int base = Math.max(WidescreenAspect.NATIVE_4_3.pixelWidth(), configuredWidth);
        if (width <= 0 || height <= 0 || nativeHeight <= 0) return base;
        HostWindow.Insets insets = safe == null ? HostWindow.Insets.NONE : safe;
        int availableWidth = Math.max(1, width - insets.left() - insets.right());
        int availableHeight = Math.max(1, height - insets.top() - insets.bottom());
        for (int candidate : WIDE_MENU_WIDTHS) {
            if ((long) candidate * availableHeight <= (long) availableWidth * nativeHeight) {
                return Math.max(base, candidate);
            }
        }
        return base;
    }
}
