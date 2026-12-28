package com.openggf.game.competition;

import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteView;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.level.Pattern;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestNativeMenuRaster {
    @Test void transparentHighPlaneRaisesLowBackgroundIntensityWithoutCoveringItsColor() {
        var patterns = patterns();
        var normal = picture(0x8000, 1, patterns, List.of(), true);
        assertEquals(5, normal.colorIndex(0, 0));
        assertFalse(normal.shadow(0, 0));
        var window = picture(0, 1, patterns, List.of(), true);
        assertEquals(5, window.colorIndex(0, 0));
        assertTrue(window.shadow(0, 0));
    }

    @Test void lowSpriteColorEOnTheFirstThreePalettesForcesNormalButColorDDoesNot() {
        for (int palette = 0; palette < 3; palette++) {
            var normal = picture(0, 1, patterns(), List.of(sprite(2, palette, false)), true);
            assertEquals(palette * 16 + 14, normal.colorIndex(0, 0));
            assertFalse(normal.shadow(0, 0));
        }
        var shadow = picture(0, 1, patterns(), List.of(sprite(3, 2, false)), true);
        assertEquals(0x2D, shadow.colorIndex(0, 0));
        assertTrue(shadow.shadow(0, 0));
        assertFalse(picture(0, 1, patterns(), List.of(sprite(3, 2, true)), true).shadow(0, 0));
    }

    @Test void highBackgroundHidesTheFirstOpaqueSpriteAndTheLaterHighSpriteCannotReplaceIt() {
        var picture = picture(0, 0x8001, patterns(),
                List.of(sprite(3, 0, false), sprite(2, 1, true)), true);
        assertEquals(5, picture.colorIndex(0, 0));
        assertFalse(picture.shadow(0, 0));
    }

    @Test void planePaletteThreeColorFIsOrdinaryCramAndSpriteOperatorsFailClosed() {
        assertEquals(0x3F, picture(0xE004, 0, patterns(), List.of(), true).colorIndex(0, 0));
        assertEquals(5, picture(0x8001, 0, patterns(), List.of(sprite(4, 3, false)), true).colorIndex(0, 0));
        assertThrows(IllegalArgumentException.class, () ->
                picture(0, 1, patterns(), List.of(sprite(4, 3, false)), true));
        assertEquals(0x3F, picture(0, 1, patterns(), List.of(sprite(4, 3, false)), false).colorIndex(0, 0));
    }

    @Test void invisibleEntriesStillSpendTheSharedNativeScanlineBudget() {
        var sat = new ArrayList<SpriteSatEntry>();
        for (int i = 0; i < 20; i++) sat.add(SpriteSatEntry.of(-64, 0, 1, 1, 0, 0, false, false, false, false));
        sat.add(sprite(2, 0, true));
        assertEquals(5, picture(0, 1, patterns(), sat, false).colorIndex(0, 0));
    }

    @Test void nativePlaneCoordinatesWrapWithIndependentFlipsAndSpriteColumnMajorTiles() {
        var p = patterns();
        p[5].setPixel(7, 7, (byte) 9);
        var a = new NativeMenuRaster.Plane(2, 1, new int[]{0, 0x1805}, -8, 0);
        var b = new NativeMenuRaster.Plane(1, 1, new int[]{1}, 0, 0);
        var frame = NativeMenuRaster.compose(a, b, p, List.of(), false, 0);
        assertEquals(9, frame.colorIndex(0, 0));
        assertEquals(9, frame.colorIndex(16, 0));
        var multi = SpriteSatEntry.of(0, 0, 2, 2, 1, 0, false, false, false, false);
        var multiFrame = picture(0, 0, p, List.of(multi), false);
        assertEquals(5, multiFrame.colorIndex(0, 0));
        assertEquals(14, multiFrame.colorIndex(0, 8));
        assertEquals(13, multiFrame.colorIndex(8, 0));
        assertEquals(15, multiFrame.colorIndex(8, 8));
    }

    @Test void lineScrollWrapsOddSizedPlanesAndFlipsPartialTilesIndependently() {
        var p = patterns();
        p[5] = new Pattern() {
            @Override public byte getPixel(int x, int y) { return (byte) (0xF0 | (1 + x + y)); }
        };
        int[] scrollA = new int[NativeMenuRaster.HEIGHT], scrollB = new int[NativeMenuRaster.HEIGHT];
        scrollA[0] = 3; scrollA[1] = -5;
        scrollB[0] = -4; scrollB[1] = 12;
        var a = new NativeMenuRaster.Plane(3, 3, new int[]{
                0x0805, 0x1005, 0,
                0, 0, 0,
                0x4005, 0, 0xB805
        }, 17, -1, scrollA);
        var b = new NativeMenuRaster.Plane(5, 1, new int[]{2, 3, 1, 4, 1}, 19, 0, scrollB);
        scrollA[0] = scrollB[0] = 0;
        var frame = NativeMenuRaster.compose(a, b, p, List.of(), true, 0);

        // The first three pixels finish A's bottom-right tile, flipped on both axes.
        assertEquals(0x13, frame.colorIndex(0, 0));
        assertEquals(0x11, frame.colorIndex(2, 0));
        assertFalse(frame.shadow(2, 0));
        assertEquals(0x28, frame.colorIndex(3, 0));
        assertTrue(frame.shadow(3, 0));
        assertEquals(0x2C, frame.colorIndex(319, 0));
        assertEquals(3, frame.colorIndex(0, 1));
        assertEquals(8, frame.colorIndex(3, 1));
        // A is transparent here. B crosses its own tile edge, then wraps on the next line.
        assertEquals(13, frame.colorIndex(11, 0));
        assertEquals(5, frame.colorIndex(12, 0));
        assertEquals(5, frame.colorIndex(11, 1));
        assertEquals(14, frame.colorIndex(12, 1));

        p[5] = new Pattern();
        var next = NativeMenuRaster.compose(a, b, p, List.of(), true, 0);
        assertEquals(14, next.colorIndex(0, 0));
        assertEquals(0x13, frame.colorIndex(0, 0), "the previous picture still owns its pixels");
    }

    @Test void missingPatternsFailAtTheFirstVisiblePixelInCompositionOrder() {
        var p = patterns();
        p[5] = null;
        int[] words = new int[41];
        words[40] = 0x7FF;
        var clear = new NativeMenuRaster.Plane(1, 1, new int[]{0}, 0, 0);
        var offscreen = new NativeMenuRaster.Plane(41, 1, words, 0, 0);
        assertEquals(7, NativeMenuRaster.compose(offscreen, clear, p, List.of(), true, 7).colorIndex(319, 0));
        var lastPixel = new NativeMenuRaster.Plane(41, 1, words, -1, 0);
        var firstPixel = new NativeMenuRaster.Plane(1, 1, new int[]{5}, 0, 0);
        assertEquals("Native scene references unavailable ROM pattern 2047", assertThrows(IllegalArgumentException.class,
                () -> NativeMenuRaster.compose(lastPixel, clear, p, List.of(), true, 7)).getMessage());
        assertEquals("Native scene references unavailable ROM pattern 5", assertThrows(IllegalArgumentException.class,
                () -> NativeMenuRaster.compose(lastPixel, firstPixel, p, List.of(), true, 7)).getMessage());
        assertTrue(assertThrows(IllegalArgumentException.class, () -> NativeMenuRaster.compose(
                lastPixel, clear, p, List.of(sprite(4, 3, true)), true, 7)).getMessage().contains("operator"));
    }

    @Test void shadowUsesNativeDacBeforeExpansionAndFadeIsAppliedBeforeIntensity() {
        var frame = picture(0, 1, patterns(), List.of(), true);
        PaletteView white = new PaletteView() {
            public byte red(int index) { return (byte) 255; }
            public byte green(int index) { return (byte) 255; }
            public byte blue(int index) { return (byte) 255; }
        };
        PaletteView[] palettes = {white, white, white, white};
        var fade = new PaletteFadePresentation();
        assertEquals(0x808080, frame.rgb(palettes, fade, DisplayColorProfile.RAW_RGB, DisplayColorExpansion.FULL)[0]);
        assertEquals(0x777777, frame.rgb(palettes, fade, DisplayColorProfile.RAW_RGB, DisplayColorExpansion.LIMITED)[0]);
        fade.set(PaletteFadePresentation.Mode.FROM_BLACK, 7, 1);
        assertEquals(0x000080, frame.rgb(palettes, fade, DisplayColorProfile.RAW_RGB, DisplayColorExpansion.FULL)[0]);
        int[] detached = frame.indexedPixels(); detached[0] = 0;
        assertEquals(5, frame.colorIndex(0, 0));
    }

    @Test void independentPortraitColoursKeepPlaneOcclusionFadeAndNativeShadow() {
        var colors=new int[16];java.util.Arrays.fill(colors,0xffffff);
        var a=new NativeMenuRaster.Plane(1,1,new int[]{0},0,0);
        var b=new NativeMenuRaster.Plane(1,1,new int[]{1},0,0);
        var custom=NativeMenuRaster.compose(a,b,patterns(),List.of(sprite(3,1,false)),true,0,
                java.util.Map.of(3,1),java.util.Map.of(1,colors));
        colors[13]=0;
        var detached=custom.portraitPalettes();detached.get(1)[13]=0;
        PaletteView black=new PaletteView() {
            public byte red(int i){return 0;}public byte green(int i){return 0;}public byte blue(int i){return 0;}
        };
        PaletteView[] nativePalettes={black,black,black,black};var fade=new PaletteFadePresentation();
        assertTrue(custom.shadow(0,0));
        assertEquals(0x808080,custom.rgb(nativePalettes,fade,DisplayColorProfile.RAW_RGB,DisplayColorExpansion.FULL)[0]);
        fade.set(PaletteFadePresentation.Mode.FROM_BLACK,7,2);
        assertEquals(0x000080,custom.rgb(nativePalettes,fade,DisplayColorProfile.RAW_RGB,DisplayColorExpansion.FULL)[0]);
        var record=NativeMenuRaster.compose(a,b,patterns(),List.of(sprite(3,0,false)),true,0,
                java.util.Map.of(3,1),java.util.Map.of(1,custom.portraitPalettes().get(1)));
        assertEquals(0x808080,record.rgb(nativePalettes,fade,DisplayColorProfile.RAW_RGB,DisplayColorExpansion.FULL)[0],
                "line-one-only fade must not fade a native line-zero record portrait");
        fade.set(PaletteFadePresentation.Mode.FROM_BLACK,7,1);
        assertEquals(0x000080,record.rgb(nativePalettes,fade,DisplayColorProfile.RAW_RGB,DisplayColorExpansion.FULL)[0]);
        var hidden=NativeMenuRaster.compose(a,new NativeMenuRaster.Plane(1,1,new int[]{0x8001},0,0),patterns(),
                List.of(sprite(3,1,false)),true,0,java.util.Map.of(3,1),java.util.Map.of(1,new int[16]));
        assertEquals(5,hidden.colorIndex(0,0));
        assertEquals(0,hidden.indexedPixels()[0]>>>8);
    }

    @Test void uploadPacksOpaqueRgbaFromTheBottomRowWithoutReversingColumns() {
        int width = NativeMenuRaster.WIDTH;
        int[] pixels = new int[width * NativeMenuRaster.HEIGHT];
        pixels[0] = 0x012345;
        pixels[width - 1] = 0x6789AB;
        pixels[pixels.length - width] = 0xCDEF01;
        pixels[pixels.length - 1] = 0x234567;
        var rgba = ByteBuffer.allocateDirect(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        NativeMenuRasterRenderer.packRgba(pixels, rgba);
        assertEquals(pixels.length * 4, rgba.remaining());
        rgba.order(ByteOrder.BIG_ENDIAN);
        assertEquals(0xCDEF01FF, rgba.getInt(0));
        assertEquals(0x234567FF, rgba.getInt((width - 1) * 4));
        assertEquals(0x012345FF, rgba.getInt((pixels.length - width) * 4));
        assertEquals(0x6789ABFF, rgba.getInt((pixels.length - 1) * 4));
    }

    @Test void widescreenDestinationRectCentersFixedNativeRasterWithoutHorizontalStretch() {
        assertArrayEquals(new int[]{0, 0, 320, 224},
                NativeMenuRasterRenderer.destinationRect(new int[]{0, 0, 320, 224}, 320));
        assertArrayEquals(new int[]{0, 0, 640, 448},
                NativeMenuRasterRenderer.destinationRect(new int[]{0, 0, 640, 448}, 0));
        assertArrayEquals(new int[]{40, 0, 360, 224},
                NativeMenuRasterRenderer.destinationRect(new int[]{0, 0, 400, 224}, 400));
        assertArrayEquals(new int[]{104, 0, 424, 224},
                NativeMenuRasterRenderer.destinationRect(new int[]{0, 0, 528, 224}, 528));
        assertArrayEquals(new int[]{240, 0, 560, 224},
                NativeMenuRasterRenderer.destinationRect(new int[]{0, 0, 800, 224}, 800));
        // Scaled 16:9 picture inside a 1600x720 phone display (viewport x=158, w=1285, h=720)
        assertArrayEquals(new int[]{286, 0, 1314, 720},
                NativeMenuRasterRenderer.destinationRect(new int[]{158, 0, 1285, 720}, 400));
        // 1920x1080 desktop at 16:9
        assertArrayEquals(new int[]{192, 0, 1728, 1080},
                NativeMenuRasterRenderer.destinationRect(new int[]{0, 0, 1920, 1080}, 400));
    }

    private static NativeMenuRaster.Picture picture(int a, int b, Pattern[] patterns,
            List<SpriteSatEntry> entries, boolean intensity) {
        return NativeMenuRaster.compose(new NativeMenuRaster.Plane(1, 1, new int[]{a}, 0, 0),
                new NativeMenuRaster.Plane(1, 1, new int[]{b}, 0, 0), patterns, entries, intensity, 0);
    }
    private static SpriteSatEntry sprite(int pattern, int palette, boolean high) {
        return SpriteSatEntry.of(0, 0, 1, 1, pattern, palette, false, false, high, false);
    }
    private static Pattern[] patterns() {
        var result = new Pattern[6];
        int[] colors = {0, 5, 14, 13, 15, 0};
        for (int i = 0; i < result.length; i++) {
            result[i] = new Pattern();
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) result[i].setPixel(x, y, (byte) colors[i]);
        }
        return result;
    }
}
