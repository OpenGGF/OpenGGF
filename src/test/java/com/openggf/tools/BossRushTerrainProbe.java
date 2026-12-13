package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.SolidTile;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

/**
 * Inspect native terrain around a prospective runway join, including tunnel ceilings.
 * Inputs are the selected cartridge method, zero-based zone and act, and a world-space
 * rectangle (left, top, right, bottom, exclusive) in decimal or hexadecimal pixels.
 * Origin: Boss Rush continuous approach investigation, 13 December 2026.
 * This diagnostic lists candidate cells. The live sensor and encounter must still qualify them.
 */
class BossRushTerrainProbe {
    @Test @RequiresRom(SonicGame.SONIC_1)
    void s1() { inspect(); }

    @Test @RequiresRom(SonicGame.SONIC_2)
    void s2() { inspect(); }

    @Test @RequiresRom(SonicGame.SONIC_3K)
    void s3k() { inspect(); }

    private static void inspect() {
        int zone = Integer.decode(System.getProperty("openggf.probe.zone"));
        int act = Integer.decode(System.getProperty("openggf.probe.act"));
        int[] bounds = Arrays.stream(System.getProperty("openggf.probe.bounds", "").split(","))
                .mapToInt(Integer::decode).toArray();
        if (bounds.length != 4 || bounds[0] < 0 || bounds[1] < 0 || bounds[0] >= bounds[2] || bounds[1] >= bounds[3]) {
            throw new IllegalArgumentException("Expected a positive rectangle left,top,right,bottom");
        }
        HeadlessTestFixture.builder().withZoneAndAct(zone, act).build();
        var manager = GameServices.level();
        var level = manager.getCurrentLevel();
        int size = level.getBlockPixelSize();
        if (bounds[2] > size * level.getLayerWidthBlocks(0) || bounds[3] > size * level.getLayerHeightBlocks(0)) {
            throw new IllegalArgumentException("Probe extends outside the loaded foreground");
        }
        System.out.printf("Terrain %s %d/%d, layout block %d px, camera %04x/%04x to %04x/%04x%n",
                GameServices.module().getGameCode(), zone, act, size,
                level.getMinX(), level.getMinY(), level.getMaxX(), level.getMaxY());
        int cell = Chunk.CHUNK_WIDTH;
        for (int y = bounds[1] & -cell; y < bounds[3]; y += cell) {
            for (int x = bounds[0] & -cell; x < bounds[2]; x += cell) {
                var desc = manager.getChunkDescAt((byte) 0, x, y);
                if (desc == null || !desc.hasPrimarySolidity() && !desc.hasSecondarySolidity()) continue;
                var chunk = level.getChunk(desc.getChunkIndex());
                if (chunk == null) continue;
                boolean h = desc.getHFlip(), v = desc.getVFlip();
                System.out.printf("Cell %04x/%04x raw=%04x primary=%s %s secondary=%s %s%n", x, y,
                        desc.get(), desc.getPrimaryCollisionMode(), shape(level, chunk.getSolidTileIndex(), h, v),
                        desc.getSecondaryCollisionMode(), shape(level, chunk.getSolidTileAltIndex(), h, v));
            }
        }
    }

    private static String shape(Level level, int index, boolean h, boolean v) {
        if (index <= 0) return "-";
        SolidTile shape = level.getSolidTile(index);
        int[] heights = new int[Chunk.CHUNK_WIDTH];
        for (int i = 0; i < heights.length; i++) {
            int height = shape.getHeightAt((byte) (h ? heights.length - 1 - i : i));
            heights[i] = v ? -height : height;
        }
        return "%02x@%02x %s".formatted(index, shape.getAngle(h, v) & 0xff, Arrays.toString(heights));
    }
}
