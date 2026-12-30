package com.openggf.configuration;

import com.openggf.DisplayViewport;
import com.openggf.platform.HostWindow;

/**
 * Pure window-sizing policy for display aspect presets.
 * When autosize is on and a fixed widescreen preset is selected, the window is derived
 * at the 2x baseline (width = pixelWidth*2, height = native height * 2). For NATIVE_4_3, or
 * when autosize is off, the caller's current window size is preserved so a
 * user's custom window is never stomped. Fill always keeps the existing window.
 */
public final class DisplayWindowPolicy {

    /** Existing default window scale relative to native pixels (640/320 = 448/224 = 2). */
    private static final int BASELINE_SCALE = 2;
    /** Native visible pixel height of the Mega Drive display. */
    private static final int PIXEL_HEIGHT = 224;

    private DisplayWindowPolicy() {
    }

    public record Resolved(int pixelWidth, int windowWidth, int windowHeight) {
    }

    private static int maxFittingWidth(int width, int height, boolean integer) {
        int maximum = WidescreenAspect.SUPER_32_9.pixelWidth();
        // fit() downscales an oversized picture to avoid cropping. Don't recommend
        // that fallback over a whole-pixel view when at least 1x native fits.
        if (integer && width >= WidescreenAspect.NATIVE_4_3.pixelWidth() && height >= PIXEL_HEIGHT) {
            return Math.min(width, maximum);
        }
        return maximum;
    }

    /** Gameplay covers the whole surface on edge-to-edge devices. Menus and controls use their own safe area. */
    public static HostWindow.Size gameplaySurface(HostWindow window) {
        if (window == null) return null;
        var size = window.framebufferSize();
        if (size == null || size.width() <= 0 || size.height() <= 0) return null;
        if (window.edgeToEdge()) return size;
        var safe = window.safeArea();
        if (safe == null) return size;
        return new HostWindow.Size(Math.max(1, size.width() - safe.left() - safe.right()),
                Math.max(1, size.height() - safe.top() - safe.bottom()));
    }

    /**
     * Pick the aligned width that leaves the fewest unused pixels at the selected scale.
     * In particular a slightly wider view can cost an entire step of integer scaling.
     * This runs only at display resolution or in the guide, never in the gameplay loop.
     */
    static int fillWidth(int width, int height, boolean integer) {
        int best = WidescreenAspect.NATIVE_4_3.pixelWidth();
        if (width <= 0 || height <= 0) return best;
        long coverage = 0;
        int maximum = maxFittingWidth(width, height, integer);
        for (int candidate = best; candidate <= maximum; candidate += 16) {
            var bounds = DisplayViewport.fitEdgeToEdge(width, height, candidate, PIXEL_HEIGHT, integer);
            long pixels = (long) bounds.width() * bounds.height();
            if (pixels > coverage) {
                coverage = pixels;
                best = candidate;
            }
        }
        return best;
    }

    /** Use the same framebuffer bounds for the setup guide's previews and recommendation as for gameplay. */
    public static DisplayViewport.Bounds gameplayBounds(int width, int height, WidescreenAspect aspect, boolean integer) {
        int logical = aspect == WidescreenAspect.FILL_SCREEN ? fillWidth(width, height, integer) : aspect.pixelWidth();
        return DisplayViewport.fitEdgeToEdge(width, height, logical, PIXEL_HEIGHT, integer);
    }

    /** The largest displayed picture at the player's scale setting. Keep the fixed preset on a tie. */
    public static WidescreenAspect bestFit(int width, int height, boolean integer) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Empty display surface");
        WidescreenAspect best = WidescreenAspect.NATIVE_4_3;
        long coverage = 0;
        int maximum = maxFittingWidth(width, height, integer);
        for (WidescreenAspect aspect : WidescreenAspect.values()) {
            if (aspect.pixelWidth() > maximum) continue;
            var bounds = gameplayBounds(width, height, aspect, integer);
            long area = (long) bounds.width() * bounds.height();
            if (area > coverage) {
                best = aspect;
                coverage = area;
            }
        }
        return best;
    }

    public static Resolved resolve(WidescreenAspect aspect, boolean autosize,
            int currentWindowWidth, int currentWindowHeight) {
        return resolve(aspect, autosize, currentWindowWidth, currentWindowHeight, null, false);
    }

    static Resolved resolve(WidescreenAspect aspect, boolean autosize, int currentWindowWidth, int currentWindowHeight,
                            HostWindow.Size surface, boolean integer) {
        if (aspect == WidescreenAspect.FILL_SCREEN) {
            int width = surface == null ? currentWindowWidth : surface.width();
            int height = surface == null ? currentWindowHeight : surface.height();
            return new Resolved(fillWidth(width, height, integer), currentWindowWidth, currentWindowHeight);
        }
        int pixelWidth = aspect.pixelWidth();
        // Derive the window only when opting into a WIDESCREEN preset with
        // autosize on. NATIVE_4_3 (and autosize-off) preserve the caller's
        // current window, so a user's custom window size is never stomped by
        // the default-true autosize flag.
        if (autosize && aspect != WidescreenAspect.NATIVE_4_3) {
            return new Resolved(pixelWidth, pixelWidth * BASELINE_SCALE, PIXEL_HEIGHT * BASELINE_SCALE);
        }
        return new Resolved(pixelWidth, currentWindowWidth, currentWindowHeight);
    }
}
