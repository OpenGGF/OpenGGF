package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedEncounterEntry;
import com.openggf.graphics.RgbaImage;
import com.openggf.physics.Direction;
import com.openggf.physics.GroundSensor;

import static org.junit.jupiter.api.Assertions.*;

/** Checks the live layout the camera draws and the bank the player's floor sensors see. */
public final class RunwayGroundCheck {
    private RunwayGroundCheck() { }

    /** Decode the untouched signpost/capsule column, bypassing the strip.
     * Matching a retained sheet to itself would miss a clipped canopy. */
    public static void verifyNativeCover(RgbaImage frame) {
        var level = GameServices.level();
        var track = level.runway;
        var recipe = track.foregroundStrip().recipe();
        int top = level.camera.getYWithShake();
        int floor = recipe.floorY() - top;
        int phase = level.camera.getXWithShake() - recipe.left();
        assertTrue(floor > 80 && floor < frame.height(), "visible native surface");
        var nativeBank = new com.openggf.level.render.PlaneRasterizer.ForegroundStrip(
                level.getCurrentLevel(), recipe.sourceX(), recipe.sourceWidth(), frame.height());
        var image = nativeBank.update(recipe.floorY(), top, level.graphicsManager);
        int player = level.camera.getFocusedSprite().getCentreX() - level.camera.getXCopy();
        int checked = 0;
        for (int y = Math.max(40, floor - 80); y < floor; y++) {
            for (int x = 0; x < frame.width(); x++) {
                int logical = (2 * x + 1) * level.cachedScreenWidth / (2 * frame.width());
                if (Math.abs(logical - player) < 48) continue;
                int expected = image.argb()[(y - floor + frame.height()) * image.width()
                        + Math.floorMod(logical + phase, image.width())];
                if ((expected >>> 24) == 0) continue;
                if (((frame.argb(x, y) ^ expected) & 0xffffff) != 0) {
                    fail("lost native cover at %d,%d expected %06x got %06x at camera %x,%x"
                            .formatted(x, y, expected & 0xffffff, frame.argb(x, y) & 0xffffff, phase + recipe.left(), top));
                }
                checked++;
            }
        }
        assertTrue(checked > 512, "test needs visible vegetation above the bank");
    }

    /** A held camera can be far from the isolated room, including beyond
     * the live layout. Sample the whole deck below the private runner.
     * Resolving the proof from the strip catches a stale or displaced plane. */
    public static void verifyStopDeck(String label, RgbaImage frame) {
        var level = GameServices.level();
        var stop = level.runway.stop;
        var strip = stop.terrain();
        int top = stop.terrainTop();
        int row = strip.recipe().floorY();
        int height = frame.height();
        int period = strip.recipe().sourceWidth();
        var picture = new com.openggf.level.render.PlaneRasterizer.ForegroundStrip(
                level.getCurrentLevel(), 0, period, height, strip::blockAt)
                .update(row, top, level.graphicsManager, level.runway.waterline(), 0, null);
        int solid = 0, missed = 0, firstX = -1, firstY = -1;
        for (int y = stop.floorY(); y < Math.min(height, stop.floorY() + 16); y++) {
            for (int x = 0; x < frame.width(); x++) {
                int column = stop.terrainX() + (2 * x + 1) * level.cachedScreenWidth / (2 * frame.width());
                int pixel = picture.argb()[(height + y + top - row) * period + column % period];
                if (pixel >>> 24 == 0) continue;
                solid++;
                if (((frame.argb(x, y) ^ pixel) & 0xFFFFFF) != 0 && missed++ == 0) {
                    firstX = x;
                    firstY = y;
                }
            }
        }
        assertTrue(solid > frame.width(), label + " needs visible deck art");
        assertEquals(0, missed, "%s lost %d/%d deck pixels from %d,%d, expected bank $%x/$%x at %d"
                .formatted(label, missed, solid, firstX, firstY, strip.recipe().sourceX(), row, stop.floorY()));
    }

    public static void departure(String label) {
        departure(label, -1);
    }

    public static void departure(String label, int extensionX) {
        var manager = GameServices.level();
        var owner = manager.activeGameModule().getLevelEventProvider();
        var layer = owner instanceof HostedEncounterEntry entry ? entry.scrollingPlatformLayer() : java.util.OptionalInt.empty();
        // The fought room can still cover the left of the picture. Check the floor the runner is on.
        var strip = manager.runway.ground();
        assertNotNull(strip, label);
        var recipe = strip.recipe();
        int first = recipe.left();
        var exit = manager.runway.capture().extension();
        if (exit != null) verifyExit(label, manager, strip, exit, extensionX, layer.isPresent());
        int period = manager.runway.sourcePeriod();
        assertTrue(first >= recipe.left() && first + period <= recipe.right(), label);
        verifyDrawing(label, manager, strip, first, layer.orElse(0));
        // A scrolling platform supports its own riders independently of its plane.
        if (layer.isEmpty()) {
            assertNotNull(manager.runway.bank, label);
            var sensor = sensor(manager);
            // Marble fits just one repeat beyond the native slope. Include
            // its actual join, then wrap the probe at the map edge.
            int start = exit != null && exit.solid() ? exit.nativeEnd() : first + period;
            int x = Math.min(start, recipe.right() - period);
            int row = recipe.floorY();
            int previous = surface(manager, sensor, x - 1, row);
            for (int i = 0; i <= period; i++) {
                int column = x + i == recipe.right() ? first : x + i;
                int value = surface(manager, sensor, column, row);
                assertTrue(Math.abs(value - previous) <= 2, label + " discontinuity at " + i);
                previous = value;
            }
        }
    }

    // A retained picture can straddle a block edge. Only a joined slope extends collision.
    // Compare each retained column with the original map, independently of the floor underneath it.
    private static void verifyExit(String label, LevelManager manager, LevelRunway.Strip ground,
                                   LevelRunway.Exit exit, int extensionX, boolean platform) {
        var level = manager.getCurrentLevel();
        int size = level.getBlockPixelSize();
        int delta = manager.runway.distance();
        var picture = exit.terrain();
        assertSame(picture, manager.runway.foregroundStrip(), label);
        if (exit.solid() && extensionX >= 0) {
            assertTrue(exit.nativeEnd() + delta >= extensionX, label);
        }
        for (int x = Math.max(0, exit.nativeStart()); x < exit.nativeEnd(); x += Chunk.CHUNK_WIDTH) {
            assertSame(picture, manager.runway.pictureStripAt((byte) 0, x), label);
            assertSame(exit.solid() ? picture : ground.test(x) ? ground : null,
                    manager.runway.stripAt((byte) 0, x), label);
            int source = x + delta;
            for (int y = 0; y < level.getLayerHeightBlocks(0) * size; y += Chunk.CHUNK_HEIGHT) {
                if (platform) {
                    assertSame(ChunkDesc.EMPTY, picture.chunkAt(x, y), label);
                } else if (extensionX >= 0 && source >= extensionX) {
                    assertSame(ground.chunkAt(x, y), picture.chunkAt(x, y), label);
                } else {
                    int index = level.getMap().getValue(0, source / size, y / size) & 255;
                    var expected = level.getBlock(index).getChunkDesc(source % size / Chunk.CHUNK_WIDTH,
                            y % size / Chunk.CHUNK_HEIGHT);
                    assertSame(expected, picture.chunkAt(x, y), label + " retained " + x + "," + y);
                }
            }
        }
    }

    public static void approach(String label) {
        var manager = GameServices.level();
        var track = manager.runway.approach;
        var strip = track.leadIn;
        if (strip == null) return;
        verifyDrawing(label, manager, strip, strip.recipe().left(), 0);
        var sensor = sensor(manager);
        int row = strip.recipe().floorY();
        int previous = track.floorY;
        for (int x = track.joinX - 16; x <= strip.recipe().right(); x++) {
            int y = surface(manager, sensor, x, row);
            if (x <= track.joinX || x == strip.recipe().right()) assertEquals(track.floorY, y, label);
            assertTrue(Math.abs(y - previous) <= 1, label);
            previous = y;
        }
    }

    private static void verifyDrawing(String label, LevelManager manager, LevelRunway.Strip strip, int first, int layer) {
        var level = manager.getCurrentLevel();
        int size = level.getBlockPixelSize();
        var recipe = strip.recipe();
        assertEquals(size, recipe.sourceWidth(), label);
        assertEquals(0, recipe.sourceX() % size, label);
        // A bank can contain very flat ground below an elaborate fringe.
        // Check every original descriptor, including the leaves and flowers
        // above the collision row, up to the next genuinely solid storey.
        int top = recipe.floorY();
        while (layer == 0 && top > 0) {
            int y = top - Chunk.CHUNK_HEIGHT;
            int id = level.getMap().getValue(layer, recipe.sourceX() / size, y / size) & 255;
            var block = level.getBlock(id);
            boolean obstruction = false, gap = true;
            for (int i = 0; i < level.getChunksPerBlockSide(); i++) {
                var c = block.getChunkDesc(i, y % size / Chunk.CHUNK_HEIGHT);
                if (c.getChunkIndex() == 0) continue;
                gap = false;
                for (int bit = 12; bit <= 15; bit++) {
                    obstruction |= manager.getSolidTileForChunkDesc(c, bit) != null;
                }
            }
            if (obstruction || gap) break;
            top = y;
        }
        for (int y = top; y < level.getLayerHeightBlocks(layer) * size; y += Chunk.CHUNK_HEIGHT) {
            int block = level.getMap().getValue(layer, recipe.sourceX() / size, y / size) & 255;
            var donor = level.getBlock(block);
            for (int x = 0; x < size; x += Chunk.CHUNK_WIDTH) {
                int drawn = first + x;
                if (drawn >= recipe.right()) break;
                var expected = donor.getChunkDesc(x / Chunk.CHUNK_WIDTH, y % size / Chunk.CHUNK_HEIGHT);
                assertSame(expected, strip.chunkAt(drawn, y), label);
            }
        }
    }

    private static GroundSensor sensor(LevelManager manager) {
        return new GroundSensor(manager.camera.getFocusedSprite(), Direction.DOWN, (byte) 0, (byte) 0, true);
    }

    public static int surfaceAt(int x, int row) {
        var level = GameServices.level();
        return surface(level, sensor(level), x, row);
    }

    private static int surface(LevelManager manager, GroundSensor sensor, int x, int y) {
        var level = manager.getCurrentLevel();
        var desc = manager.getChunkDescAt((byte) 0, x, y);
        assertNotNull(desc);
        var player = manager.camera.getFocusedSprite();
        int bit = player.getTopSolidBit();
        assertTrue(desc.isSolidityBitSet(bit));
        assertFalse(desc.getVFlip());
        var chunk = level.getChunk(desc.getChunkIndex());
        var shape = level.getSolidTile(bit >= 0x0E ? chunk.getSolidTileAltIndex() : chunk.getSolidTileIndex());
        int column = x % Chunk.CHUNK_WIDTH;
        int h = shape.getHeightAt((byte) (desc.getHFlip() ? Chunk.CHUNK_WIDTH - 1 - column : column));
        assertTrue(h > 0);
        int expected = y + Chunk.CHUNK_HEIGHT - h;
        var hit = sensor.scan((short) (x - player.getCentreX()), (short) (expected - 1 - player.getCentreY()));
        assertNotNull(hit);
        assertEquals(0, hit.distance(), "native floor contact at " + Integer.toHexString(x));
        assertNotEquals(0, hit.tileId());
        return expected;
    }
}
