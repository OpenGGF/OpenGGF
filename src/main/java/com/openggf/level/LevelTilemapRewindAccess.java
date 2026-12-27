package com.openggf.level;

/** Engine-only geometry rebind for rewind and live layout changes. */
public final class LevelTilemapRewindAccess {
    private LevelTilemapRewindAccess() { }

    public static void rebindCurrentLevelGeometryForRestore(LevelManager manager) {
        rebindCurrentLevelGeometryAfterLayoutChange(manager);
        if (manager.tilemapManager != null) {
            manager.tilemapManager.invalidateGeometryCachesForRewindRestore();
        } else {
            manager.invalidateForegroundTilemap();
        }
    }

    /** Updates a level's layout geometry while keeping its live animation owners. */
    public static void rebindCurrentLevelGeometryAfterLayoutChange(LevelManager manager) {
        if (manager.level == null) throw new IllegalStateException("Geometry rebind requires the current level");
        manager.blockPixelSize = manager.level.getBlockPixelSize();
        manager.chunksPerBlockSide = manager.level.getChunksPerBlockSide();
        manager.cacheLevelDimensions();
        if (manager.tilemapManager != null) {
            manager.tilemapManager.updateGeometry(manager.buildGeometry());
        }
    }

    public static void invalidateGeometryCachesForRestore(LevelManager manager) {
        if (manager.getCurrentLevel() instanceof MutableLevel mutable) mutable.rebuildRewindLookups();
        LevelTilemapManager tilemaps = manager.getTilemapManager();
        if (tilemaps != null) {
            tilemaps.invalidateGeometryCachesForRewindRestore();
        } else {
            // Preserve the existing early/no-tilemap invalidation seam.
            manager.invalidateAllTilemaps();
        }
    }
}
