package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** The strip must follow the live art and palette without replacing the pixel store. */
@RequiresRom(SonicGame.SONIC_2)
class TestRunwayForegroundStrip {
    @ParameterizedTest
    @ValueSource(ints = {128, 256})
    void openingDrawReadsOneBankAndRewindRestoresTheWholeImage(int period) {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var level = GameServices.level();
        level.ensureForegroundTilemapData();
        var tiles = level.tilemapManager;
        var original = level.runway.capture();
        byte[] expected = tiles.getForegroundTilemapData().clone();
        level.runway.start(new LevelRunway.Recipe(0x2900, period, 0, 0x800, 0x400, 0x440));
        // The start of the act is in view and stays there until it has scrolled away.
        GameServices.camera().setX((short) 0x3F0);
        level.runway.beforePlacement();
        tiles.setForegroundStrip(level.runway.foregroundStrip());
        int[] reads = {0};
        tiles.ensureForegroundTilemapData((layer, x, y) -> {
            reads[0]++;
            return level.getBlockAtPosition(layer, x, y);
        }, level.zoneFeatureProvider, level.currentZone, level.parallaxManager, level.verticalWrapEnabled);
        assertFalse(Arrays.equals(expected, tiles.getForegroundTilemapData()), "the strip replaced the level");
        assertArrayEquals(level.buildForegroundImageForComparison(), tiles.getForegroundTilemapData());
        int bank = period / Chunk.CHUNK_WIDTH * (level.cachedFgHeightPx / Chunk.CHUNK_HEIGHT);
        int cells = 0x800 / level.blockPixelSize * (level.cachedFgHeightPx / level.blockPixelSize);
        assertTrue(reads[0] <= bank + cells, "lookups for one bank and the repeated cells: " + reads[0]);

        level.runway.restore(original);
        level.ensureForegroundTilemapData();
        assertArrayEquals(expected, tiles.getForegroundTilemapData());
    }

    @ParameterizedTest
    @ValueSource(ints = {128, 256})
    void aLayoutEditChangesJustTheEditedRepeat(int period) {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var level = GameServices.level();
        level.ensureForegroundTilemapData();
        var tiles = level.tilemapManager;
        level.runway.start(new LevelRunway.Recipe(0x2900, period, 0, 0x800, 0x400, 0x440));
        tiles.setForegroundStrip(level.runway.foregroundStrip());
        int editX = 3 * period;
        LevelTilemapManager.BlockLookup edited = (layer, x, y) -> {
            boolean replace = x >= editX && x < editX + level.blockPixelSize && y >= 0x400 && y < 0x480;
            return level.getBlockAtPosition(layer, x, replace ? y - 0x100 : y);
        };
        byte[] expected = tiles.buildForegroundImageForComparison(edited, level.zoneFeatureProvider, level.currentZone);
        assertFalse(Arrays.equals(expected, level.buildForegroundImageForComparison()), "the changed block is visible");
        tiles.ensureForegroundTilemapData(edited, level.zoneFeatureProvider, level.currentZone,
                level.parallaxManager, level.verticalWrapEnabled);
        assertArrayEquals(expected, tiles.getForegroundTilemapData());
    }

    @Test
    void lateOpeningRebasesTheCameraAndKeepsTheCollisionRowMask() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var manager = GameServices.level();
        var camera = GameServices.camera();
        // Finish five repeats past the first wrap with the old camera
        // locked ahead of the entire rebased view. Preserve the lagged copy.
        camera.setMinX((short) 0x650);
        camera.setMaxX((short) 0x650);
        camera.setX((short) 0x650);
        camera.setXCopy((short) 0x640);
        var player = camera.getFocusedSprite();
        com.openggf.sprites.NativePositionOps.writeXPosResetSubpixel(player, 0x700);
        manager.runway.start(new LevelRunway.Recipe(0x2900, 16, 0, 0x800, 0x400, 0x440));
        assertEquals(0x3D0, camera.getX());
        assertEquals(0x3C0, camera.getXCopy());
        assertEquals(0x480, player.getCentreX());
        assertEquals(0x280, manager.runway.distance());
        assertEquals(0, camera.getMinX());
        assertEquals(0x800 - camera.getWidth(), camera.getMaxX());
        manager.runway.beforePlacement();
        assertEquals(0x3D0, camera.getX());
        assertEquals(0x480, player.getCentreX());
        // Find_Tile (s2.asm:43366-43368) masks the layout row over 16 blocks.
        byte foreground = 0;
        int x = player.getCentreX(), y = 0x440;
        var block = manager.getBlockAtPosition(foreground, x, y);
        var cell = manager.getChunkDescAt(foreground, x, y);
        assertNotNull(block);
        assertNotNull(cell);
        assertSame(block, manager.getBlockAtPosition(foreground, x, y - 0x800));
        assertSame(cell, manager.getChunkDescAt(foreground, x, y + 0x800));
        assertSame(cell, manager.getChunkDescAt(foreground, x, y - 0x800, true));
    }

    @Test
    void cameraEasingAndAChangedBankDuringStagingKeepTheBudget() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var manager = GameServices.level();
        var level = manager.getCurrentLevel();
        var graphics = GameServices.graphics();
        var strip = new PlaneRasterizer.ForegroundStrip(level, 0x2B00, 128, 224);
        int floor = 0x440;
        int top = floor - 160;
        for (int i = 0; i < 9; i++) {
            assertNull(strip.stage(floor - 16, top + i, graphics, Integer.MAX_VALUE, 0, null));
        }
        // A new bank restarts the bounded copy. A camera that keeps moving
        // by two pixels never forces a restart or a one-shot replacement.
        for (int i = 0; i < 14; i++) {
            assertNull(strip.stage(floor, top - i * 2, graphics, Integer.MAX_VALUE, 0, null), "seed " + i);
        }
        for (int dy = -28; dy <= 16; dy++) {
            var current = strip.stage(floor, top + dy, graphics, Integer.MAX_VALUE, 0, null);
            var reference = new PlaneRasterizer.ForegroundStrip(level, 0x2B00, 128, 224);
            assertNotNull(current, "seed completed");
            assertArrayEquals(reference.update(floor, top + dy, graphics).argb(), current.argb(), "top " + dy);
        }
    }

    @Test
    void aCycleElsewhereOnTheSameLineDoesNotRepaintTheSeededBank() {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var tile = new Pattern();
        tile.setPixel(0, 0, (byte) 1);
        class CountedArt extends Pattern {
            int reads;
            // Delegate the independent change check to the stock pattern.
            // A subclass would otherwise compute each word through getPixel.
            @Override long packedWord(int word) { return tile.packedWord(word); }
            @Override public byte getPixel(int x, int y) {
                reads++;
                return tile.getPixel(x, y);
            }
        }
        var art = new CountedArt();
        var level = new DelegatingLevel(GameServices.level().getCurrentLevel()) {
            @Override public Pattern getPattern(int index) { return art; }
        };
        int left = 0x2900, floor = 0x440, top = floor - 160;
        var strip = new PlaneRasterizer.ForegroundStrip(level, left, 128, 224);
        var graphics = GameServices.graphics();
        for (int draw = 0; draw < 14; draw++) {
            assertNull(strip.stage(floor, top, graphics, Integer.MAX_VALUE, 0, null));
        }
        assertTrue(art.reads > 0);
        int line = level.getChunk(GameServices.level().getChunkDescAt((byte) 0, left, floor).getChunkIndex())
                .getPatternDesc(0, 0).getPaletteIndex();
        var ink = level.getPalette(line).getColor(8);
        byte red = ink.r;
        try {
            // PalCycle_GHZ (_inc/PaletteCycle.asm:47-66) cycles indices 8..11.
            // A whole line invalidation here would re-read static terrain pixels.
            art.reads = 0;
            ink.r ^= (byte) 0xE0;
            assertNotNull(strip.stage(floor, top, graphics, Integer.MAX_VALUE, 0, null));
            assertEquals(0, art.reads, "a cycle during staging must not undo the row budget");
            tile.setPixel(0, 0, (byte) 8);
            var newArt = strip.update(floor, top, graphics);
            assertTrue(art.reads > 0);
            int[] before = newArt.argb().clone();
            art.reads = 0;
            ink.r = red;
            var cycled = strip.update(floor, top, graphics);
            assertTrue(art.reads > 0, "the replacement now uses the cycled ink");
            assertFalse(Arrays.equals(before, cycled.argb()));
        } finally {
            ink.r = red;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {16, 128})
    void stableRepeatedDrawsAndLiveTileChanges(int width) {
        HeadlessTestFixture.builder().withZoneAndAct(0, 1).build();
        var manager = GameServices.level();
        var level = manager.getCurrentLevel();
        var graphics = GameServices.graphics();
        int left = 0x2900;
        int floor = 0x440;
        int top = floor - 160;
        var strip = new PlaneRasterizer.ForegroundStrip(level, left, width, 224);
        var first = strip.update(floor, top, graphics);
        int[] reference = first.argb().clone();
        assertTrue(Arrays.stream(reference).anyMatch(pixel -> pixel != 0));
        for (int i = 0; i < 300; i++) assertSame(first, strip.update(floor, top, graphics));

        var desc = manager.getChunkDescAt((byte) 0, left, floor);
        var tile = level.getChunk(desc.getChunkIndex()).getPatternDesc(0, 0);
        var pattern = level.getPattern(tile.getPatternIndex());
        var palette = level.getPalette(tile.getPaletteIndex());
        var colour = palette.getColor(1);
        byte oldPixel = pattern.getPixel(0, 0);
        byte red = colour.r;
        // Fourteen draws of four pattern rows cover both halves of
        // the anchored bank. Do not publish any partial picture.
        var staged = new PlaneRasterizer.ForegroundStrip(level, left, width, 224);
        for (int draw = 0; draw < 14; draw++) {
            assertNull(staged.stage(floor, top, graphics, Integer.MAX_VALUE, 0, null));
            assertNull(staged.current());
        }
        try {
            pattern.setPixel(0, 0, (byte) (oldPixel == 1 ? 2 : 1));
            var animated = strip.update(floor, top, graphics);
            assertSame(first.argb(), animated.argb());
            assertFalse(Arrays.equals(reference, animated.argb()));
            // The art changed after its row was copied into the hidden strip.
            var exposed = staged.stage(floor, top, graphics, Integer.MAX_VALUE, 0, null);
            assertNotNull(exposed);
            assertArrayEquals(animated.argb(), exposed.argb());
            assertSame(exposed, staged.stage(floor, top, graphics, Integer.MAX_VALUE, 0, null));
            assertSame(animated, strip.update(floor, top, graphics));
            pattern.setPixel(0, 0, (byte) 1);
            var beforeCycle = strip.update(floor, top, graphics);
            int[] before = beforeCycle.argb().clone();
            colour.r ^= (byte) 0xE0;
            var cycled = strip.update(floor, top, graphics);
            assertNotSame(beforeCycle, cycled);
            assertSame(first.argb(), cycled.argb());
            assertFalse(Arrays.equals(before, cycled.argb()));
        } finally {
            pattern.setPixel(0, 0, oldPixel);
            colour.r = red;
        }
        assertArrayEquals(reference, strip.update(floor, top, graphics).argb());
        // A vertical aperture change clears pixels above a raised storey.
        var clipped = strip.update(floor, floor + 8, graphics);
        assertTrue(Arrays.stream(clipped.argb(), 0, 232 * width).allMatch(pixel -> pixel == 0));
        assertArrayEquals(reference, strip.update(floor, top, graphics).argb());
    }
}
