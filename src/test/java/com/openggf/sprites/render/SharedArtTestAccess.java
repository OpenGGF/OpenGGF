package com.openggf.sprites.render;

import com.openggf.level.Pattern;

import java.util.ArrayList;
import java.util.List;

/** Test access to the tiles a player renderer draws, for tests outside this package. */
public final class SharedArtTestAccess {
    private SharedArtTestAccess() { }

    /** Tiles a renderer draws for a frame: position, flags and pixels, independent of bank IDs. */
    public static List<String> drawn(PlayerSpriteRenderer renderer, int frame) {
        List<String> tiles = new ArrayList<>();
        renderer.drawNativeTiles(frame, 100, 100, (patternIndex, hFlip, vFlip, palette, x, y) -> {
            Pattern pattern = renderer.patternAt(patternIndex);
            tiles.add(x + "," + y + "," + hFlip + "," + vFlip + "," + palette + ":"
                    + (pattern == null ? "outside bank" : pixels(pattern)));
        });
        return tiles;
    }

    /**
     * Draws every frame in order on both renderers, so every slot any DPLC writes holds the
     * same source in both, then asserts both draw the same tiles over a seeded random
     * sequence of frames.
     */
    public static void assertSameTiles(PlayerSpriteRenderer expected, PlayerSpriteRenderer actual,
                                       int frames, long seed, String name) {
        for (int frame = 0; frame < frames; frame++) {
            drawn(expected, frame);
            drawn(actual, frame);
        }
        var random = new java.util.Random(seed);
        for (int step = 0; step < frames * 8; step++) {
            int frame = random.nextInt(frames);
            org.junit.jupiter.api.Assertions.assertEquals(drawn(expected, frame), drawn(actual, frame),
                    name + " step " + step + " frame " + frame);
        }
    }

    /** {@link #assertSameTiles(PlayerSpriteRenderer, PlayerSpriteRenderer, int, long, String)} over every frame. */
    public static void assertSameTiles(PlayerSpriteRenderer expected, PlayerSpriteRenderer actual, long seed,
                                       String name) {
        org.junit.jupiter.api.Assertions.assertEquals(expected.mappingFrameCount(), actual.mappingFrameCount(), name);
        assertSameTiles(expected, actual, expected.mappingFrameCount(), seed, name);
    }

    static String pixels(Pattern pattern) {
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        pattern.copyInto(pixels, 0);
        return java.util.HexFormat.of().formatHex(pixels);
    }
}
