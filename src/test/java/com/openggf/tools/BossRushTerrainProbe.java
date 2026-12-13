package com.openggf.tools;

import com.openggf.game.GameServices;
import com.openggf.level.Chunk;
import com.openggf.level.Level;
import com.openggf.level.SolidTile;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;

import java.util.Arrays;
import java.util.stream.Stream;

/**
 * Inspect native terrain around a prospective runway join, including tunnel ceilings.
 * Inputs are the selected cartridge method, zero-based zone and act, and a world-space
 * rectangle (left, top, right, bottom, exclusive) in decimal or hexadecimal pixels.
 * For several independent loads in one fork, use openggf.probe.requests with semicolon-separated
 * sets of six numbers (zone,act,left,top,right,bottom). Each runs with a fresh fixture.
 * Origin: Boss Rush continuous approach investigation, 13 December 2026.
 * This diagnostic lists candidate cells. The live sensor and encounter must still qualify them.
 */
public class BossRushTerrainProbe {
    @ParameterizedTest @MethodSource("requests") @RequiresRom(SonicGame.SONIC_1)
    void s1(int zone, int act, int[] bounds) { inspect(zone, act, bounds); }

    @ParameterizedTest @MethodSource("requests") @RequiresRom(SonicGame.SONIC_2)
    void s2(int zone, int act, int[] bounds) { inspect(zone, act, bounds); }

    @ParameterizedTest @MethodSource("requests") @RequiresRom(SonicGame.SONIC_3K)
    void s3k(int zone, int act, int[] bounds) { inspect(zone, act, bounds); }

    static Stream<Arguments> requests() {
        String requests = System.getProperty("openggf.probe.requests", System.getProperty("openggf.probe.zone")
                + "," + System.getProperty("openggf.probe.act") + "," + System.getProperty("openggf.probe.bounds"));
        return Arrays.stream(requests.split(";")).map(request -> {
            int[] fields = Arrays.stream(request.split(",")).map(String::strip).mapToInt(Integer::decode).toArray();
            if (fields.length != 6) throw new IllegalArgumentException("Expected zone,act,left,top,right,bottom");
            return Arguments.of(fields[0], fields[1], Arrays.copyOfRange(fields, 2, 6));
        });
    }

    private static void inspect(int zone, int act, int[] bounds) {
        if (bounds.length != 4 || bounds[0] < 0 || bounds[1] < 0 || bounds[0] >= bounds[2] || bounds[1] >= bounds[3]) {
            throw new IllegalArgumentException("Expected a positive rectangle left,top,right,bottom");
        }
        HeadlessTestFixture.builder().withZoneAndAct(zone, act).build();
        inspectCurrent(bounds);
    }

    /** The post-reload map and its chunks can differ from a freshly loaded act. */
    public static void inspectCurrent(int... bounds) {
        var manager = GameServices.level();
        int zone = manager.getCurrentZone(), act = manager.getCurrentAct();
        var level = manager.getCurrentLevel();
        int size = level.getBlockPixelSize();
        int width = size * level.getLayerWidthBlocks(0);
        int height = size * level.getLayerHeightBlocks(0);
        System.out.printf("Terrain %s %d/%d, layout block %d px, camera %04x/%04x to %04x/%04x, map %04x/%04x%n",
                GameServices.module().getGameCode(), zone, act, size,
                level.getMinX(), level.getMinY(), level.getMaxX(), level.getMaxY(), width, height);
        if (Boolean.getBoolean("openggf.probe.clip")) {
            bounds[2] = Math.min(bounds[2], width);
            bounds[3] = Math.min(bounds[3], height);
        }
        if (bounds[0] >= bounds[2] || bounds[1] >= bounds[3] || bounds[2] > width || bounds[3] > height) {
            throw new IllegalArgumentException("Probe extends outside the loaded foreground");
        }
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
