package com.openggf.graphics;

import java.util.ArrayList;
import java.util.List;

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
    private final List<Runnable> writes = new ArrayList<>();
    private final List<Runnable> releases = new ArrayList<>();
    private static final int PATTERNS_PER_TICK = 4096 / com.openggf.level.Pattern.PATTERN_SIZE_IN_ROM;
    private boolean uploaded, columnsReady, ready, claimed, palettesInstalled, installed;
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
            try {
                ScopedValue.where(BUILD, prepared).run(assemble);
                return prepared;
            } catch (Throwable failure) {
                owner.paletteTextures().enqueueAbortedReleases(prepared.releases);
                prepared.releases.clear();
                throw failure;
            }
        }
    }

    boolean owns(GraphicsManager candidate) { return owner == candidate; }

    void deferPalette(Runnable upload) { writes.add(upload); }

    void deferRelease(Runnable release) { releases.add(release); }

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

    /** Replays deferred palette writes straight after the outgoing palette texture clears. */
    public void installPalettes() {
        if (BUILD.isBound() || !claimed || installed || palettesInstalled) {
            throw new IllegalStateException("Invalid prepared palette installation");
        }
        palettesInstalled = true;
        replayReleases();
        replayWrites();
    }

    public void install(Runnable publishDescriptors) {
        if (BUILD.isBound() || !claimed || installed) throw new IllegalStateException("Invalid prepared atlas installation");
        installed = true;
        owner.installLevelAtlas(atlas);
        try {
            if (!palettesInstalled) {
                palettesInstalled = true;
                replayReleases();
                replayWrites();
            }
            publishDescriptors.run();
            if (tilemap != null) owner.getTilemapGpuRenderer().takePreparedPlanes(tilemap);
        } finally {
            if (tilemap != null) tilemap.releasePreparedPlanes();
        }
    }

    public void discard() {
        if (!claimed) {
            releaseFence();
            // Cancellation can interrupt page allocation before the whole atlas is initialised.
            atlas.cleanup();
            if (tilemap != null) tilemap.releasePreparedPlanes();
            writes.clear();
            replayReleases();
        }
    }

    private void replayWrites() {
        if (writes.isEmpty()) return;
        try {
            writes.forEach(Runnable::run);
        } finally {
            writes.clear();
        }
    }

    private void replayReleases() {
        owner.paletteTextures().drainAbortedReleases();
        if (releases.isEmpty()) return;
        try {
            releases.forEach(Runnable::run);
        } finally {
            releases.clear();
        }
    }
}
