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
        // Twelve draws of four pattern rows cover 160 pixels above this
        // foot contact and 224 below it. Do not publish any partial bank.
        var staged = new PlaneRasterizer.ForegroundStrip(level, left, width, 224);
        for (int draw = 0; draw < 12; draw++) {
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
