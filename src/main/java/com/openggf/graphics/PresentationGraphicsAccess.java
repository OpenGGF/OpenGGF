package com.openggf.graphics;


/** Engine-only geometry and private art bridge. The bank handle is bound to the actual render host and owner. */
public final class PresentationGraphicsAccess {
    private PresentationGraphicsAccess() { }
    private static void engineCaller() {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(PresentationGraphicsAccess.class);
        if(caller.getClassLoader()!=PresentationGraphicsAccess.class.getClassLoader())
            throw new SecurityException("Presentation bridge belongs to the engine renderer");
    }
    public static final class TrailBank {
        private final GraphicsManager graphics;
        private final Object owner;
        private final int base;
        private final long generation;
        private boolean released;
        private TrailBank(GraphicsManager graphics,Object owner,int base) {
            this.graphics=graphics;this.owner=owner;this.base=base;generation=graphics.presentationTrailGeneration(owner);
        }
    }
    public static TrailBank acquire(GraphicsManager graphics,Object owner) {
        engineCaller();return new TrailBank(graphics,owner,graphics.presentationTrailBank(owner));
    }
    public static int base(TrailBank bank,GraphicsManager graphics,Object owner) {
        engineCaller();
        if(!valid(bank,graphics,owner))
            throw new IllegalArgumentException("Trail bank belongs to another owner or render host");
        return bank.base;
    }
    public static boolean valid(TrailBank bank,GraphicsManager graphics,Object owner) {
        engineCaller();return bank!=null&&!bank.released&&bank.graphics==graphics&&bank.owner==owner
                &&graphics.presentationTrailBankValid(owner,bank.base,bank.generation);
    }
    public static void release(TrailBank bank,Object owner) {
        engineCaller();if(bank==null)return;
        if(bank.owner!=owner)throw new IllegalArgumentException("Trail bank belongs to another owner");
        if(!bank.released) {
            if(bank.graphics.presentationTrailBankValid(owner,bank.base,bank.generation))bank.graphics.releasePresentationTrailBank(owner);
            bank.released=true;
        }
    }
    public static void restoreFrozenPattern(GraphicsManager graphics, SpritePresentation.PatternVersion version, int id) {
        engineCaller(); graphics.restoreFrozenPattern(version, id);
    }
    /** Free physical slots, including unopened pages and reclaimed slots. */
    public static int availablePatternSlots(PatternAtlas atlas) {
        engineCaller();
        return atlas.availableSlots();
    }

    public static boolean maskIsPerInstance(GraphicsManager graphics) {
        engineCaller(); return graphics.presentationMaskIsPerInstance();
    }

    /**
     * One caller check for a whole draw batch (a picture's frozen restores, viewport, mask and quad draws).
     * The check only ever admits a fixed engine call site, so the handle carries that verdict without a
     * stack walk per pattern. Hold it in engine-private state; never hand it to creator code.
     */
    public static Batch batch(GraphicsManager graphics) {
        engineCaller(); return new Batch(java.util.Objects.requireNonNull(graphics, "graphics"));
    }
    public static final class Batch {
        private final GraphicsManager graphics;
        private Batch(GraphicsManager graphics) { this.graphics = graphics; }
        public boolean boundTo(GraphicsManager graphics) { return this.graphics == graphics; }
        /** Replay screen-space fills through the same ordered queue as a live LevelOverlayCanvas. */
        public boolean queueScreenRect(SpritePresentation.Geometry geometry, boolean first) {
            if (!(geometry instanceof GLCommand.PresentationPrimitive rect) || rect.screenSpaceHeight() == 0) {
                return false;
            }
            if (first) {
                graphics.flushPatternBatch();
                graphics.enqueueDebugLineState();
            }
            // screenSpaceRect stores each ARGB byte divided by 255 in the immutable primitive.
            int argb = Math.round(rect.alpha() * 255) << 24 | Math.round(rect.red() * 255) << 16
                    | Math.round(rect.green() * 255) << 8 | Math.round(rect.blue() * 255);
            GLCommand.queueScreenRect(graphics, rect.screenSpaceHeight(), rect.x1(), rect.y1(),
                    rect.x2(), rect.y2(), argb);
            return true;
        }

        public void restoreFrozenPattern(SpritePresentation.PatternVersion version, int id) {
            graphics.restoreFrozenPattern(version, id);
        }
        public void restoreFrozenPatterns(SpritePresentation.Frame frame) {
            graphics.restoreFrozenPatterns(frame);
        }
        /** Caller owns the batch until flushPatternBatch. A false result leaves the queue untouched. */
        public boolean beginTileRegions() { return graphics.beginEffectPatterns(); }

        /** Half-open bounds in a displayed 8 by 8 tile. Only valid inside a successful beginTileRegions. */
        public void renderTileRegion(int id, int palette, boolean flipX, boolean flipY, boolean priority,
                                     int x, int y, int left, int right, int top, int bottom) {
            graphics.drawPatternRegion(id, palette, flipX, flipY, priority, x, y, left, right, top, bottom);
        }

        public void renderTileRows(int id, Object descriptor, int palette, boolean hFlip, boolean vFlip,
                                   boolean priority, int x, int y, int start, int end) {
            graphics.renderPatternRowsWithId(id, descriptor, palette, hFlip, vFlip, priority, x, y, start, end);
        }
        private ScreenBandBatch bands;
        /** Only inside a fresh screen-space pattern batch. Finish before changing the scissor. */
        public boolean beginScreenBands() {
            bands = graphics.beginScreenBands();
            return bands != null;
        }

        public void screenBandTile(int id, int word, int x, int y, int bottom, int top) {
            bands.tile(id, word, x, y, bottom, top);
        }

        public void finishScreenBands() {
            bands.finish();
            bands = null;
        }

        public boolean maskIsPerInstance() { return graphics.presentationMaskIsPerInstance(); }
        public Viewport viewport() { return currentViewport(graphics); }
        /** {@code tint} is 0xAARRGGBB: alpha blends the shaded picture toward the RGB colour. */
        public void render(int id, int palette, boolean hFlip, boolean vFlip, boolean priority, int rowStart,
                           int rowEnd, float[] quad, float hue, float opacity, int tint) {
            graphics.renderPresentationPattern(id, palette, hFlip, vFlip, priority, rowStart, rowEnd, quad, hue,
                    opacity, tint);
        }
    }

    /** Bounds of the supported current orthographic projection, in logical top-left pixels. */
    public record Viewport(float left, float top, float right, float bottom) {
        public boolean outside(float left, float top, float right, float bottom) {
            // NaNs fail open; retain boundary-touching quads conservatively.
            return right < this.left || left > this.right || bottom < this.top || top > this.bottom;
        }
        public boolean outside(float[] quad, int cameraX, int cameraY) {
            float left = Float.POSITIVE_INFINITY, top = left;
            float right = Float.NEGATIVE_INFINITY, bottom = right;
            for (int i = 0; i < 8; i += 2) {
                if (!Float.isFinite(quad[i]) || !Float.isFinite(quad[i + 1])) return false;
                left = Math.min(left, quad[i] - cameraX); right = Math.max(right, quad[i] - cameraX);
                top = Math.min(top, quad[i + 1] - cameraY); bottom = Math.max(bottom, quad[i + 1] - cameraY);
            }
            return outside(left, top, right, bottom);
        }
    }
    public static Viewport viewport(GraphicsManager graphics) {
        engineCaller(); return currentViewport(graphics);
    }
    private static Viewport currentViewport(GraphicsManager graphics) {
        if (SpritePresentation.isPreparing(graphics)) return null;
        float[] m = graphics.getProjectionMatrixBuffer();
        if (m == null || m.length != 16 || m[0] == 0 || m[5] == 0 || m[15] != 1) return null;
        for (int i = 0; i < 16; i++) {
            if (!Float.isFinite(m[i])) return null;
            if (i != 0 && i != 5 && i != 10 && i != 12 && i != 13 && i != 14 && i != 15 && m[i] != 0) return null;
        }
        float x0 = (-1 - m[12]) / m[0], x1 = (1 - m[12]) / m[0];
        float y0 = (-1 - m[13]) / m[5], y1 = (1 - m[13]) / m[5];
        var projection = graphics.getProjectionSource();
        int height = projection != null && projection.isFBOProjectionActive()
                ? projection.getCurrentDisplayHeight() : graphics.getConfiguredScreenHeightPx();
        return new Viewport(Math.min(x0, x1), height - Math.max(y0, y1),
                Math.max(x0, x1), height - Math.min(y0, y1));
    }

    public static void render(GraphicsManager graphics, int id, int palette, boolean hFlip, boolean vFlip,
                              boolean priority, int rowStart, int rowEnd, float[] quad, float hue, float opacity) {
        render(graphics, id, palette, hFlip, vFlip, priority, rowStart, rowEnd, quad, hue, opacity, 0);
    }

    /** {@code tint} is 0xAARRGGBB: alpha blends the shaded picture toward the RGB colour. */
    public static void render(GraphicsManager graphics, int id, int palette, boolean hFlip, boolean vFlip,
                              boolean priority, int rowStart, int rowEnd, float[] quad, float hue, float opacity,
                              int tint) {
        engineCaller();
        graphics.renderPresentationPattern(id, palette, hFlip, vFlip, priority, rowStart, rowEnd, quad, hue, opacity,
                tint);
    }
}
