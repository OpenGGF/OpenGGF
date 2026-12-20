package com.openggf.graphics;

import java.util.concurrent.atomic.AtomicInteger;

import static com.openggf.platform.gl.GL.*;

/**
 * Private art residency for a stock level build. Only the worker can see the
 * CPU atlas. The frame thread allocates and uploads its textures on the
 * runway. Until publication the running game still owns the display.
 */
public final class PreparedLevelGraphics {
    static final ScopedValue<PreparedLevelGraphics> BUILD = ScopedValue.newInstance();
    // Android implements ScopedValue with ThreadLocal. Skip even that lookup on
    // the render hot path when no thread is assembling or rehearsing a world.
    private static final AtomicInteger activeBuilds = new AtomicInteger();
    // Sprite staging uses the real upload stream, but still resolves the
    // destination's private palette banks. BUILD would also turn off DPLCs.
    static final ScopedValue<PreparedLevelGraphics> PALETTES = ScopedValue.newInstance();
    final RenderContext.Registry contexts = new RenderContext.Registry();
    final PaletteTextureOwner palettes;
    final PatternAtlas atlas;
    final TilemapGpuRenderer tilemap;
    private final GraphicsManager owner;
    private volatile Thread stagingThread;
    private static final int PATTERNS_PER_TICK = 4096 / com.openggf.level.Pattern.PATTERN_SIZE_IN_ROM;
    private boolean uploaded, columnsReady, ready, claimed, installed, discarded;
    private long transferFence;

    private PatternAtlas.Entry[] sessionSlots;

    private PreparedLevelGraphics(GraphicsManager owner, PatternAtlas.Entry[] slots) {
        this.owner = owner;
        palettes = new PaletteTextureOwner(owner, true);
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
            return prepareWorld(graphics -> {
                assemble.run();
                return graphics;
            });
        }

        @FunctionalInterface
        public interface Assembly<T, E extends Exception> {
            T assemble(PreparedLevelGraphics graphics) throws E;
        }

        /** Even module and roster construction can allocate character palettes.
         * Keep the whole unpublished world, including abort cleanup, in scope. */
        public <T, E extends Exception> T prepareWorld(Assembly<T, E> assembly) throws E {
            var prepared = new PreparedLevelGraphics(owner, slots);
            activeBuilds.incrementAndGet();
            try {
                return ScopedValue.where(BUILD, prepared).where(PALETTES, prepared)
                        .call(() -> assembly.assemble(prepared));
            } catch (Exception | Error failure) {
                prepared.discard();
                throw failure;
            } finally {
                activeBuilds.decrementAndGet();
            }
        }
    }

    boolean owns(GraphicsManager candidate) { return owner == candidate; }

    /** Identifies the bounded transfer completed on this tick for the frame profiler. */
    public enum Transfer {
        PAGE, PATTERNS, LOOKUP, FOREGROUND_STORAGE, BACKGROUND_STORAGE, BACKGROUND_COLUMN, COMPLETE;

        public final String section = "level.runway.stage." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Only the frame thread owns GL. Spread allocation and uploads over the runway. */
    public Transfer stage(int columnWidth, int tileBudget) {
        if (owner.isGlInitialized() && !owner.isHeadlessMode()) {
            if (owner.paletteTextures().isOffGlThread()) throw new IllegalStateException("Stage on the render thread");
            stagingThread = Thread.currentThread();
        }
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
        return hasActiveBuild();
    }

    static boolean hasActiveBuild() {
        return activeBuilds.get() > 0 && BUILD.isBound();
    }

    /** Resolve the startup table against private pattern storage, without a GL upload or fence. */
    public void rehearseSpriteTable(Runnable prepare) {
        if (uploaded || columnsReady || claimed) throw new IllegalStateException("Not an initial sprite table");
        activeBuilds.incrementAndGet();
        try {
            ScopedValue.where(BUILD, this).where(PALETTES, this).run(() -> owner.prepareLevelSprites(atlas, prepare));
        } finally {
            activeBuilds.decrementAndGet();
        }
    }

    /** A CPU sprite table needs only the destination pattern bank. */
    public void prepareSpriteTable(Runnable prepare) {
        if (!uploaded || columnsReady) throw new IllegalStateException("Invalid table preparation");
        ScopedValue.where(PALETTES, this).run(() -> owner.prepareLevelSprites(atlas, prepare));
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

    /** Adopt the worker's CPU owners once, before any live level callbacks. */
    public void install(Runnable publishDescriptors) {
        if (PALETTES.isBound() || !claimed || installed || discarded || owner.paletteTextures().isOffGlThread()) {
            throw new IllegalStateException("Invalid prepared atlas installation");
        }
        installed = true;
        try {
            owner.installLevelAtlas(atlas);
            owner.installLevelPalettes(this);
            publishDescriptors.run();
            if (tilemap != null) owner.getTilemapGpuRenderer().takePreparedPlanes(tilemap);
        } finally {
            if (tilemap != null) tilemap.releasePreparedPlanes();
        }
    }

    public void discard() {
        if (installed || discarded) return;
        if (stagingThread != null && stagingThread != Thread.currentThread()) {
            // Keep the reservation intact for release on its GL thread.
            throw new IllegalStateException("Cannot discard GL-staged prepared graphics off the GL thread");
        }
        discarded = true;
        ScopedValue.where(PALETTES, this).run(palettes::clearPaletteTextures);
        contexts.reset();
        if (stagingThread == null) {
            atlas.cleanupHeadless();
            return;
        }
        releaseFence();
        // Cancellation can interrupt allocation before the whole atlas is initialised.
        atlas.cleanup();
        if (tilemap != null) tilemap.releasePreparedPlanes();
        owner.paletteTextures().drainFrameChanges();
    }
}
