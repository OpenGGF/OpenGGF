package com.openggf.game.modzone;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

import java.util.List;
import java.util.Optional;

/** Internal construction path, keeping the studio model outside the public mod API. */
public final class ModZoneCreations {
    public static com.openggf.level.objects.creation.LookSet looks(ModZoneLevelData data) { return data.looks(); }
    private ModZoneCreations() { }
    public static com.openggf.level.objects.creation.CreationLibrary library(ModZoneLevelData data) {
        return data.creations();
    }
    public static ModZoneLevelData create(int formatVersion, int zoneIndex, int blockGridSide,
                            int width, int height, int minX, int maxX, int minY, int maxY,
                            byte[] patterns, byte[] chunks, byte[] blocks,
                            byte[] foregroundMap, byte[] backgroundMap,
                            byte[] solidHeights, byte[] solidWidths, byte[] solidAngles,
                            int[] primaryCollision, int[] secondaryCollision,
                            byte[][] paletteLines, Optional<ModZoneHostMetadata> hostMetadata,
                            List<ModPaletteClaim> paletteClaims, List<ObjectSpawn> objects,
                            List<RingSpawn> rings, int patternCount, int chunkCount,
                            int blockCount, ModLevelSettings settings,
                       com.openggf.level.objects.creation.CreationLibrary creations, com.openggf.level.objects.creation.LookSet looks) {
        return new ModZoneLevelData(formatVersion, zoneIndex, blockGridSide, width, height, minX, maxX, minY, maxY, patterns, chunks, blocks, foregroundMap, backgroundMap, solidHeights, solidWidths, solidAngles, primaryCollision, secondaryCollision, paletteLines, hostMetadata, paletteClaims, objects, rings, patternCount, chunkCount, blockCount, settings, creations, looks);
    }
}
