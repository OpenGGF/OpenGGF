package com.openggf.editor;

import com.openggf.stageplay.runtime.StageplayWorldPresentation;

/**
 * Editor-only canvas framing. Pan requests are independent of the authoring cursor
 * and history. Fractional zoom reveals additional world area through native-sized
 * render tiles; whole-number zoom retains native pixel framing.
 */
public final class EditorCanvasNavigation {
    public static final float MIN_ZOOM = .2f;
    public static final int MAX_ZOOM = 8;
    /** Two steps show more of the level; the others are whole numbers. */
    private static final int NATIVE_ZOOM_INDEX = 2;
    private static final int ZOOM_STEPS = NATIVE_ZOOM_INDEX + MAX_ZOOM;
    private int zoomIndex = NATIVE_ZOOM_INDEX;
    private int nativeWidth = 320;
    private int nativeHeight = 224;
    private Frame frame;
    private boolean fullView;
    private double pendingX, pendingY, slid;

    public record Pan(double dx, double dy) {
        public boolean moved() { return dx != 0 || dy != 0; }
    }

    /**
     * The part of the window that shows the level, in framebuffer pixels from the top left.
     * {@code scale} is the size of a level pixel at zoom 1. The hotbar floats over the bottom
     * {@code barHeight} pixels, from {@code barX} on for {@code barWidth}.
     */
    public record Frame(int windowHeight, int x, int y, int width, int height, int scale,
                        int barX, int barWidth, int barHeight) {
        public Frame {
            if (width <= 0 || height <= 0 || scale <= 0 || barHeight < 0 || barHeight >= height)
                throw new IllegalArgumentException("Canvas dimensions must be positive");
        }
        /** Level pixels across at zoom 1; the last one may run past the edge. */
        public int logicalWidth() { return Math.ceilDiv(width, scale); }
        public int logicalHeight() { return Math.ceilDiv(height, scale); }
        /** Whole level pixels in OpenGL's terms: from the bottom left, reaching past the edge where they must. */
        public int[] glViewport() {
            int w = logicalWidth() * scale, h = logicalHeight() * scale;
            return new int[] {x, windowHeight - y - h, w, h};
        }
        /** {@code {x, y, inside}} in level pixels at zoom 1; under the hotbar is outside. */
        public int[] map(double px, double py) {
            boolean bar = py >= y + height - barHeight && px >= barX && px < barX + barWidth;
            boolean inside = !bar && px >= x && py >= y && px < x + width && py < y + height;
            return new int[] {(int) Math.floor((px - x) / scale), (int) Math.floor((py - y) / scale), inside ? 1 : 0};
        }
    }

    /** Whether the creator asked for the level alone, without the bars around it. */
    public boolean fullView() { return fullView; }
    public void toggleFullView() { fullView = !fullView; }

    private boolean cornerMap = true;
    /** Whether the creator wants the small map of the whole level, where the window has room for one. */
    public boolean cornerMap() { return cornerMap; }
    public void toggleCornerMap() { cornerMap = !cornerMap; }

    /** Where the level is drawn, or null for the engine's own native-sized picture. */
    public Frame frame() { return frame; }

    /** {@link EditorCanvasCamera#setFrame} keeps the picture still while this changes. */
    void setFrame(Frame next) { frame = next; }

    public float zoom() { return (float) zoomAt(zoomIndex); }

    /**
     * The magnification of a step. Below 1 a level pixel still covers a whole number of screen
     * pixels: half and a quarter of the frame's scale, rounded.
     */
    private double zoomAt(int index) {
        if (index >= NATIVE_ZOOM_INDEX) return index - NATIVE_ZOOM_INDEX + 1;
        double share = index == 0 ? .25 : .5;
        if (frame == null) return share;
        int scale = frame.scale;
        double zoom = scale < 3 ? share : Math.max(1, Math.round(scale * share)) / (double) scale;
        return Math.max(zoom, Math.min(1, leastZoom(frame.logicalWidth(), frame.logicalHeight())));
    }

    /** A very wide window would ask for more level than one picture can hold. */
    private static double leastZoom(int width, int height) {
        double side = StageplayWorldPresentation.MAX_SOURCE_SIDE - 2, pixels = StageplayWorldPresentation.MAX_SOURCE_PIXELS * .99;
        return Math.max(Math.max(width, height) / side, Math.sqrt(width * (double) height / pixels));
    }

    public String zoomLabel() {
        float zoom = zoom();
        if (zoom >= 1) return Integer.toString((int) zoom);
        return Float.toString(Math.round(zoom * 100) / 100f);
    }

    /** Size of the native picture, used while no frame is set. */
    public void setViewportSize(int width, int height) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Canvas dimensions must be positive");
        nativeWidth = width;
        nativeHeight = height;
    }

    /** Size of the view in level pixels at zoom 1. */
    public int viewWidth() { return frame == null ? nativeWidth : frame.logicalWidth(); }
    public int viewHeight() { return frame == null ? nativeHeight : frame.logicalHeight(); }
    /** As {@link #viewHeight()}, without the strip the hotbar floats over. */
    public int clearHeight() {
        return frame == null ? nativeHeight : Math.max(1, (frame.height - frame.barHeight) / frame.scale);
    }

    /** Moves the view by logical screen pixels; positive X reveals world to the right. */
    public void panBy(double screenDx, double screenDy) {
        requireFinite(screenDx, screenDy);
        pendingX += screenDx / zoom();
        pendingY += screenDy / zoom();
        slid += Math.abs(screenDx) + Math.abs(screenDy);
    }

    /** How far the view was slid since the last call, in whole logical screen pixels. Zooming is not sliding. */
    int consumeSlide() {
        int whole = (int) slid;
        slid -= whole;
        return whole;
    }

    /** Steps through the supported scales while keeping the pointer's world point stationary. */
    public void zoomAt(int steps, double logicalX, double logicalY) {
        requireFinite(logicalX, logicalY);
        int next = (int) Math.clamp((long) zoomIndex + steps, 0, ZOOM_STEPS - 1);
        pendingX += logicalX / zoomAt(zoomIndex) - logicalX / zoomAt(next);
        pendingY += logicalY / zoomAt(zoomIndex) - logicalY / zoomAt(next);
        zoomIndex = next;
    }

    public void zoomIn() { zoomAt(1, viewWidth() * .5, clearHeight() * .5); }
    public void zoomOut() { zoomAt(-1, viewWidth() * .5, clearHeight() * .5); }
    public void resetZoom() { zoomAt(NATIVE_ZOOM_INDEX - zoomIndex, viewWidth() * .5, clearHeight() * .5); }

    public double worldOffset(double logicalCoordinate) {
        if (!Double.isFinite(logicalCoordinate)) throw new IllegalArgumentException("Canvas coordinate must be finite");
        return logicalCoordinate / zoomAt(zoomIndex);
    }

    /** Called once per editor sync. Retains subpixel deltas until they form a native pixel. */
    public Pan consumePan() {
        double x = (int) pendingX, y = (int) pendingY;
        pendingX -= x;
        pendingY -= y;
        return new Pan(x, y);
    }

    public void reset() {
        zoomIndex = NATIVE_ZOOM_INDEX;
        pendingX = pendingY = slid = 0;
    }

    private static void requireFinite(double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) throw new IllegalArgumentException("Canvas movement must be finite");
    }
}
