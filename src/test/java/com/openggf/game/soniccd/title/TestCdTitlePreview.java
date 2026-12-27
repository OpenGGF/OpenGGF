package com.openggf.game.soniccd.title;

import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Frame;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Sprite;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCdTitlePreview {
    private static final int RED = 0xff0000ff, GREEN = 0x00ff00ff, BLUE = 0x0000ffff;

    private final byte[] tiles = new byte[0x800 * 32];
    private final int[] plane = new int[64 * 32];
    private final int[] palette = new int[64];

    @Test
    void expandsAllEightChannelLevelsWithTheOriginalRounding() {
        plane[0] = 1;
        tiles[32] = 0x12;
        tiles[33] = 0x34;
        tiles[34] = 0x56;
        tiles[35] = 0x78;
        for (int i = 0; i < 8; i++) palette[i + 1] = (i << 1) | (i << 5) | (i << 9);
        var image = CdTitlePreview.raster(new Frame(tiles, new BitSet(), plane, new int[plane.length],
                palette, y -> 0, y -> 0, List.of(), 256, true));

        for (int i = 0; i < 8; i++) {
            int grey = (i * 255 + 3) / 7;
            assertEquals((grey << 24) | (grey << 16) | (grey << 8) | 255, rgba(image, i, 0));
        }
    }

    @Test
    void transparentPixelsRevealSpritesAndEmblemInPriorityOrder() {
        palette[1] = 0x00e;
        palette[2] = 0x0e0;
        palette[0x13] = 0xe00;
        plane[0] = 0x8001;
        plane[1] = 1;
        tiles[32] = 0x11;
        tiles[33] = 0x10;
        tiles[64] = tiles[65] = 0x22;
        tiles[96] = 0x33;
        tiles[128] = 0x40;
        var sprites = List.of(new Sprite(0, 0, 0, 2), new Sprite(8, 0, 0, 2),
                new Sprite(0, 0, 0, 0xe004), new Sprite(0, 0, 0, 0xa003));
        var frame = new Frame(tiles, new BitSet(), plane, new int[plane.length], palette,
                y -> 0, y -> 0, sprites, 256, true);
        Image image = CdTitlePreview.raster(frame);

        assertEquals(0x000000ff, rgba(image, 0, 0), "first high sprite wins even in black");
        assertEquals(BLUE, rgba(image, 1, 0), "second high sprite");
        assertEquals(RED, rgba(image, 2, 0), "high emblem above low sprites");
        assertEquals(GREEN, rgba(image, 3, 0), "low sprite through a hole in the emblem");
        assertEquals(GREEN, rgba(image, 8, 0), "low sprite above low emblem");

        Arrays.fill(tiles, (byte) 0);
        assertArrayEquals(new byte[image.rgba().length], CdTitlePreview.raster(frame).rgba());
        assertEquals(BLUE, rgba(image, 1, 0), "older image retains its pixels");
    }

    @Test
    void clippingKeepsTheFlippedOriginColumnStrideAndWrappedSpriteTiles() {
        palette[1] = 0x00e;
        palette[2] = 0x0e0;
        palette[3] = 0xe00;
        // A 2x3 piece starting at tile 0x7ff uses [0x7ff, 0, 1] then [2, 3, 4].
        tiles[3 * 32 + 5 * 4 + 1] = 0x10;
        tiles[5 * 4 + 3] = 0x02;
        tiles[0x7ff * 32] = 0x30;
        var sprites = List.of(new Sprite(-5, -10, 6, 0x1fff), new Sprite(255, 223, 6, 0x7ff));
        var image = CdTitlePreview.raster(new Frame(tiles, new BitSet(), plane, new int[plane.length],
                palette, y -> 0, y -> 0, sprites, 256, true));

        assertEquals(RED, rgba(image, 0, 0));
        assertEquals(GREEN, rgba(image, 3, 0));
        assertEquals(BLUE, rgba(image, 10, 13));
        assertEquals(BLUE, rgba(image, 255, 223));
    }

    @Test
    void emptySpriteListStillWrapsAndFlipsPlaneAWithoutDrawingPlaneB() {
        palette[1] = 0x00e;
        tiles[32] = 0x10;
        tiles[0] = 0x10;
        plane[plane.length - 1] = 0x9801;
        plane[0] = 1;
        int[] background = new int[plane.length];
        background[1] = 1;
        var image = CdTitlePreview.raster(new Frame(tiles, new BitSet(), plane, background, palette,
                y -> y == 0 ? 1 : 0, y -> 0, List.of(), 256, true, -1, 0));

        assertEquals(RED, rgba(image, 0, 0));
        assertEquals(RED, rgba(image, 0, 1));
        assertEquals(0, rgba(image, 8, 0), "background stays transparent");
        assertEquals(0, rgba(image, 8, 1), "tile zero on the emblem is empty");
    }

    private static int rgba(Image image, int x, int y) {
        return ByteBuffer.wrap(image.rgba()).getInt((y * image.width() + x) * 4);
    }
}
