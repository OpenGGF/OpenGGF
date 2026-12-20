package com.openggf.configuration;

/**
 * Pure window-sizing policy for display aspect presets.
 * When autosize is on AND a widescreen preset is selected, the window is derived
 * at the 2x baseline (width = pixelWidth*2, height = native height * 2). For NATIVE_4_3, or
 * when autosize is off, the caller's current window size is preserved so a
 * user's custom window is never stomped.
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

    /**
     * The preset covering the largest part of the gameplay surface at uniform scale.
     * Compare actual pixel shapes, as the preset names round the column-aligned widths.
     * For equal coverage prefer the narrower view.
     */
    public static WidescreenAspect bestFit(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Empty display surface");
        double idealWidth = (double) width * PIXEL_HEIGHT / height;
        WidescreenAspect best = WidescreenAspect.NATIVE_4_3;
        double coverage = 0;
        for (WidescreenAspect aspect : WidescreenAspect.values()) {
            double fit = Math.min(idealWidth, aspect.pixelWidth()) / Math.max(idealWidth, aspect.pixelWidth());
            if (fit > coverage) {
                best = aspect;
                coverage = fit;
            }
        }
        return best;
    }

    public static Resolved resolve(WidescreenAspect aspect, boolean autosize,
            int currentWindowWidth, int currentWindowHeight) {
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
