package com.openggf.editor.ground;

import com.openggf.level.MutableLevel;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a ready hill does to a player who runs over it: up and down with the feet on the ground, leaning with the slope. */
public final class GroundWalk {
    private final int hill, wide = GroundShape.HILL.columns() * 16, high = GroundShape.HILL.rows() * 16 - 8;
    private int foot = Integer.MIN_VALUE, top = Integer.MAX_VALUE, flying, up, down;

    public GroundWalk(int hill) { this.hill = hill; }

    public void note(AbstractPlayableSprite player) {
        int x = player.getCentreX(), angle = (byte) player.getAngle();
        if (x < hill - 4) foot = player.getCentreY();
        if (x < hill || x > hill + wide) return;
        top = Math.min(top, player.getCentreY());
        if (player.getAir()) flying++;
        up = Math.min(up, angle);
        down = Math.max(down, angle);
    }

    public void check(String where) {
        String seen = where + ": from " + foot + " to " + top + ", slopes " + up + " to " + down + ", " + flying + " frames in the air";
        assertTrue(foot - top >= high - 9 && foot - top <= high + 9, seen);
        assertTrue(up < -8 && down > 8 && flying == 0, seen);
    }

    /** Every part of the ground is the same in two levels. */
    public static void same(MutableLevel expected, MutableLevel actual) {
        for (int i = 0; i < expected.getPatternCount(); i++) for (int p = 0; p < 64; p++)
            assertEquals(expected.getPattern(i).getPixel(p % 8, p / 8), actual.getPattern(i).getPixel(p % 8, p / 8), "tile " + i);
        for (int i = 0; i < expected.getChunkCount(); i++) assertArrayEquals(expected.getChunk(i).saveState(), actual.getChunk(i).saveState(), "piece " + i);
        for (int i = 0; i < expected.getBlockCount(); i++) assertArrayEquals(expected.getBlock(i).saveState(), actual.getBlock(i).saveState(), "block " + i);
        for (int i = 0; i < expected.getSolidTileCount(); i++) {
            var before = expected.getSolidTile(i);
            var after = actual.getSolidTile(i);
            assertArrayEquals(before.heights, after.heights, "shape " + i);
            assertArrayEquals(before.widths, after.widths, "shape " + i);
            assertEquals(before.getAngle(), after.getAngle(), "shape " + i);
        }
        assertArrayEquals(expected.getMap().getData(), actual.getMap().getData());
    }
}
