package com.openggf.graphics;

import java.util.ArrayList;
import java.util.List;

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
    private boolean uploaded, ready, claimed, installed;

    private PreparedLevelGraphics(GraphicsManager owner) {
        this.owner = owner;
        atlas = owner.createPatternAtlas(false);
        // Build with the same stream/coverage rules, without submitting
        // any commands to the renderer that still draws the source level.
        tilemap = owner.getTilemapGpuRenderer() == null ? null : new TilemapGpuRenderer();
        atlas.beginLevelBuild();
    }

    public static PreparedLevelGraphics prepare(GraphicsManager owner, Runnable assemble) {
        var prepared = new PreparedLevelGraphics(owner);
        ScopedValue.where(BUILD, prepared).run(assemble);
        return prepared;
    }

    void deferPalette(Runnable upload) { writes.add(upload); }

    /** Only the frame thread owns GL. Spread allocation and uploads over the runway. */
    public boolean ready() {
        if (ready) return true;
        if (!atlas.isInitialized() && owner.isGlInitialized() && !owner.isHeadlessMode()) {
            atlas.init();
            return false;
        }
        if (!uploaded) {
            atlas.finishLevelBuild();
            uploaded = true;
            if (tilemap != null) return false;
        }
        if (tilemap != null) tilemap.uploadPreparedPlanes();
        ready = true;
        return true;
    }

    /** A CPU sprite table needs only the destination pattern bank. */
    public void prepareSpriteTable(Runnable prepare) {
        if (!ready || claimed) throw new IllegalStateException("Invalid table preparation");
        owner.prepareLevelSprites(atlas, prepare);
    }

    public void claim() {
        if (!ready || claimed) throw new IllegalStateException("Invalid prepared atlas reservation");
        claimed = true;
    }

    public void install(Runnable publishDescriptors) {
        if (BUILD.isBound() || !claimed || installed) throw new IllegalStateException("Invalid prepared atlas installation");
        installed = true;
        owner.installLevelAtlas(atlas);
        try {
            writes.forEach(Runnable::run);
            publishDescriptors.run();
            if (tilemap != null) owner.getTilemapGpuRenderer().takePreparedPlanes(tilemap);
        } finally {
            if (tilemap != null) tilemap.releasePreparedPlanes();
        }
    }

    public void discard() {
        if (!claimed) {
            if (atlas.isInitialized()) atlas.cleanup();
            if (tilemap != null) tilemap.releasePreparedPlanes();
        }
    }
}
