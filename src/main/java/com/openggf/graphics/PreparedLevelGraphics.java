package com.openggf.graphics;

import java.util.Arrays;

import static org.lwjgl.opengl.GL11.glFlush;
import static org.lwjgl.opengl.GL32.*;

/**
 * Private art residency for a stock level build. Only the worker can see the
 * CPU atlas. The frame thread allocates and uploads its textures on the
 * runway. Until publication the running game still owns the display.
 */
public final class PreparedLevelGraphics {
    static final ScopedValue<PreparedLevelGraphics> BUILD = ScopedValue.newInstance();
    final PatternAtlas atlas;
    final TilemapGpuRenderer tilemap;
    private final GraphicsManager owner;
    // Prepared CPU-side palette state accumulated while BUILD is bound. Uploaded
    // once from the live palette owners on the render thread in installPalettes().
    private final PaletteView[] preparedLines = new PaletteView[64];
    private boolean hasPreparedLines;
    private PaletteView[] preparedUnderwater;
    private PaletteView preparedUnderwaterNormal0;
    private boolean hasPreparedUnderwater;
    private boolean hasPreparedFade;
    private PaletteFadePresentation.Mode preparedFadeMode = PaletteFadePresentation.Mode.NONE;
    private int preparedFadeSteps;
    private int preparedFadeLineMask;
    private boolean hasPreparedLatch;
    private boolean preparedLatched;
    private boolean hasPreparedScopedWorld;
    private Object preparedScopedWorld;
    private static final int PATTERNS_PER_TICK = 4096 / com.openggf.level.Pattern.PATTERN_SIZE_IN_ROM;
    private boolean uploaded, columnsReady, ready, claimed, palettesInstalled, installed, discarded;
    private long transferFence;

    private PatternAtlas.Entry[] sessionSlots;

    private PreparedLevelGraphics(GraphicsManager owner, PatternAtlas.Entry[] slots) {
        this.owner = owner;
        sessionSlots = slots;
        atlas = owner.createPatternAtlas(false);
        // Build with the same stream/coverage rules, without submitting
        // any commands to the renderer that still draws the source level.
        tilemap = owner.getTilemapGpuRenderer() == null ? null : new TilemapGpuRenderer();
        atlas.beginLevelBuild(sessionSlots);
    }

    /** Capture slot coordinates on the frame thread. The loader receives
     * immutable entries and allocates its own backing pages and slot counts. */
    public static final class Reservation {
        private final GraphicsManager owner;
        private final PatternAtlas.Entry[] slots;

        public Reservation(GraphicsManager owner) {
            this.owner = owner;
            var live = owner.getPatternAtlas();
            slots = live == null ? new PatternAtlas.Entry[0] : live.sessionSlots();
        }

        public PreparedLevelGraphics prepare(Runnable assemble) {
            var prepared = new PreparedLevelGraphics(owner, slots);
            ScopedValue.where(BUILD, prepared).run(assemble);
            return prepared;
        }
    }

    boolean owns(GraphicsManager candidate) { return owner == candidate; }

    void recordPaletteLine(PaletteView palette, int line) {
        if (line >= 0 && line < preparedLines.length) {
            preparedLines[line] = palette;
            hasPreparedLines = true;
        }
    }

    void recordUnderwaterPalette(PaletteView[] palettes, PaletteView normalLine0) {
        preparedUnderwater = palettes == null ? null : palettes.clone();
        preparedUnderwaterNormal0 = normalLine0;
        hasPreparedUnderwater = true;
    }

    void recordFade(PaletteFadePresentation.Mode mode, int steps, int lineMask) {
        preparedFadeMode = mode == null ? PaletteFadePresentation.Mode.NONE : mode;
        preparedFadeSteps = steps;
        preparedFadeLineMask = lineMask;
        hasPreparedFade = true;
    }

    void recordLatch(boolean latched) {
        preparedLatched = latched;
        hasPreparedLatch = true;
    }

    void recordScopedWorld(Object world) {
        preparedScopedWorld = world;
        hasPreparedScopedWorld = true;
    }

    void clearScopedWorld(Object world) {
        if (preparedScopedWorld == world) {
            preparedScopedWorld = null;
            hasPreparedScopedWorld = false;
        }
    }

    void clearPreparedPalettes() {
        Arrays.fill(preparedLines, null);
        hasPreparedLines = false;
        preparedUnderwater = null;
        preparedUnderwaterNormal0 = null;
        hasPreparedUnderwater = false;
        hasPreparedFade = false;
        preparedFadeMode = PaletteFadePresentation.Mode.NONE;
        preparedFadeSteps = 0;
        preparedFadeLineMask = 0;
        hasPreparedLatch = false;
        preparedLatched = false;
        hasPreparedScopedWorld = false;
        preparedScopedWorld = null;
    }

    /** Identifies the bounded transfer completed on this tick for the frame profiler. */
    public enum Transfer {
        PAGE, PATTERNS, LOOKUP, FOREGROUND_STORAGE, BACKGROUND_STORAGE, BACKGROUND_COLUMN, COMPLETE;

        public final String section = "level.runway.stage." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Only the frame thread owns GL. Spread allocation and uploads over the runway. */
    public Transfer stage(int columnWidth, int tileBudget) {
        if (!uploaded) {
            if (sessionSlots != null) {
                if (atlas.stageSessionPatterns(sessionSlots, owner.getPatternAtlas(), PATTERNS_PER_TICK)) {
                    sessionSlots = null;
                }
                return Transfer.PATTERNS;
            }
            if (owner.isGlInitialized() && !owner.isHeadlessMode() && !atlas.isInitialized()) {
                atlas.allocateLevelPage();
                return Transfer.PAGE;
            }
            if (atlas.isInitialized() && !atlas.stageLevelPatterns(PATTERNS_PER_TICK, owner.getPatternAtlas())) return Transfer.PATTERNS;
            atlas.finishLevelBuild();
            uploaded = true;
            return Transfer.PATTERNS;
        }
        return tilemap == null ? Transfer.COMPLETE : tilemap.stagePreparedPlanes(owner.getTilemapGpuRenderer(), columnWidth, tileBudget);
    }

    /** Only the destination's private descriptor texture is writable before publication. */
    public void stageColumn(int firstTile, int tileCount) {
        if (columnsReady || !uploaded) throw new IllegalStateException("Cannot write prepared column");
        if (tilemap != null) tilemap.uploadPreparedColumn(owner.getTilemapGpuRenderer(), firstTile, tileCount);
    }

    public boolean columnsReady() { return columnsReady; }

    /** Poll once. The old world keeps running if any private transfer is still queued. */
    public boolean ready() {
        if (!columnsReady) return false;
        if (transferFence != 0) {
            int result = glClientWaitSync(transferFence, 0, 0L);
            if (result == GL_TIMEOUT_EXPIRED) return false;
            if (result == GL_WAIT_FAILED) throw new IllegalStateException("Terrain upload fence failed");
            releaseFence();
        }
        ready = true;
        return true;
    }

    private void releaseFence() {
        if (transferFence != 0) glDeleteSync(transferFence);
        transferFence = 0;
    }

    public static boolean assembling() {
        return BUILD.isBound();
    }

    /** Resolve the startup table against private pattern storage, without a GL upload or fence. */
    public void rehearseSpriteTable(Runnable prepare) {
        if (uploaded || columnsReady || claimed) throw new IllegalStateException("Not an initial sprite table");
        ScopedValue.where(BUILD, this).run(() -> owner.prepareLevelSprites(atlas, prepare));
    }

    /** A CPU sprite table needs only the destination pattern bank. */
    public void prepareSpriteTable(Runnable prepare) {
        if (!uploaded || columnsReady) throw new IllegalStateException("Invalid table preparation");
        owner.prepareLevelSprites(atlas, prepare);
        if (atlas.isInitialized()) {
            transferFence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (transferFence == 0) throw new IllegalStateException("Could not fence prepared terrain");
            glFlush();
        }
        columnsReady = true;
    }

    public void claim() {
        if (!ready || claimed) throw new IllegalStateException("Invalid prepared atlas reservation");
        claimed = true;
    }

    /** Uploads the prepared palette state authoritatively from its live owners on the render thread. */
    public void installPalettes() {
        if (BUILD.isBound() || !claimed || installed || discarded || palettesInstalled) {
            throw new IllegalStateException("Invalid prepared palette installation");
        }
        palettesInstalled = true;
        var palettes = owner.paletteTextures();
        palettes.flushDeferredBankGpuWork();
        try {
            if (hasPreparedScopedWorld) {
                palettes.bindScopedPaletteWorld(preparedScopedWorld);
            }
            if (hasPreparedLines) {
                for (int line = 0; line < preparedLines.length; line++) {
                    if (preparedLines[line] != null) {
                        palettes.cacheImmediatePaletteTexture(preparedLines[line], line);
                    }
                }
            }
            if (hasPreparedUnderwater) {
                palettes.cacheUnderwaterPaletteTexture(preparedUnderwater, preparedUnderwaterNormal0);
            }
            if (hasPreparedFade) {
                if (preparedFadeMode == PaletteFadePresentation.Mode.NONE) {
                    palettes.clearPaletteFadePresentation();
                } else {
                    palettes.setPaletteFadePresentation(preparedFadeMode, preparedFadeSteps, preparedFadeLineMask);
                }
            }
            if (hasPreparedLatch) {
                palettes.setPaletteUploadLatched(preparedLatched);
            }
        } finally {
            clearPreparedPalettes();
        }
    }

    public void install(Runnable publishDescriptors) {
        if (BUILD.isBound() || !claimed || installed || discarded) throw new IllegalStateException("Invalid prepared atlas installation");
        if (!palettesInstalled) installPalettes();
        installed = true;
        owner.installLevelAtlas(atlas);
        try {
            publishDescriptors.run();
            if (tilemap != null) owner.getTilemapGpuRenderer().takePreparedPlanes(tilemap);
        } finally {
            if (tilemap != null) tilemap.releasePreparedPlanes();
        }
    }

    public void discard() {
        if (installed || discarded) return;
        discarded = true;
        clearPreparedPalettes();
        if (owner.paletteTextures().isOffGlThread()) {
            // Late retirement from a worker thread (e.g. HostedGameHandoff.retire on an in-flight
            // build) has no GL context and must only clean CPU-side resources.
            if (transferFence != 0 || atlas.isInitialized()) {
                throw new IllegalStateException("Cannot discard GL-staged prepared graphics off the GL thread");
            }
            atlas.cleanupHeadless();
            return;
        }
        releaseFence();
        // Cancellation can interrupt page allocation before the whole atlas is initialised.
        atlas.cleanup();
        if (tilemap != null) tilemap.releasePreparedPlanes();
        owner.paletteTextures().flushDeferredBankGpuWork();
    }
}
