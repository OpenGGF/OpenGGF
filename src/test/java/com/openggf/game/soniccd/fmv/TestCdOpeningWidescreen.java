package com.openggf.game.soniccd.fmv;

import com.openggf.NativeMenuPresentationAccess;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestCdOpeningWidescreen {
    private static final int WIDE = 528;

    @Test
    void theBorderFillsAWideWindowAndFadesWithTheNativePicture() throws Exception {
        CdTestMedia.usaCue();
        try {
            Pictures normal = capture(320);
            Pictures wide = capture(WIDE);
            assertEquals(normal.vints(), wide.vints());
            assertNative(normal.playing(), wide.playing());
            assertNative(normal.fading(), wide.fading());
            assertBorder(wide.playing());
            assertBorder(wide.fading());
            assertNotEquals(wide.playing().argb(0, 0), wide.fading().argb(0, 0), "the sides fade too");
        } finally {
            TestEnvironment.resetAll();
        }
    }

    private record Pictures(RgbaImage playing, RgbaImage fading, long vints) { }

    private static void assertNative(RgbaImage normal, RgbaImage wide) {
        int left = (WIDE - 320) / 2;
        for (int y = 0; y < 224; y++) {
            assertArrayEquals(row(normal, 0, 320, y), row(wide, left, 320, y), "native line " + y);
        }
    }

    /** Above the picture the border repeats every 160 pixels, so a wrong side cell or seam breaks the repeat. */
    private static void assertBorder(RgbaImage wide) {
        for (int y = 0; y < 40; y++) {
            assertArrayEquals(row(wide, 160, WIDE - 160, y), row(wide, 0, WIDE - 160, y), "border line " + y);
        }
        for (int x : new int[]{0, WIDE - 104}) {
            for (int y = 40; y < 224; y += 8) {
                int[] cells = row(wide, x, 104, y);
                assertTrue(Arrays.stream(cells).distinct().count() > 1, "the border at " + x + ", line " + y);
                assertTrue(Arrays.stream(cells).noneMatch(argb -> argb == 0xFF000000), "no gap at " + x + ", line " + y);
            }
        }
    }

    private static int[] row(RgbaImage image, int x, int width, int y) {
        int start = y * image.width() + x;
        return Arrays.copyOfRange(image.pixels(), start, start + width);
    }

    private static int[] borderPalette(CdOpeningProgram program) {
        return Arrays.copyOfRange(program.screen().paletteEntries(), 0x10, 0x20);
    }

    private static Pictures capture(int width) throws Exception {
        TestEnvironment.resetAll();
        var start = new Bk2FrameInput(0, 0, 0, true, "Start");
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null);
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(disc, new SonicCdGameModule(), 0, 0, settings);
            CdOpeningProgram program = null;
            for (int i = 0; program == null || program.streamer().banksTaken() < 2; i++) {
                assertTrue(i < 4000, "the title's first attract entry plays the opening");
                session.step(null);
                if (session.loop().getCurrentGameMode() == GameMode.OPTIONS
                        && NativeMenuPresentationAccess.screen(session.loop()) instanceof CdFmvScreen screen) {
                    program = screen.program();
                }
            }
            RgbaImage playing = session.render();
            int[] lit = borderPalette(program);
            for (int i = 0; Arrays.equals(lit, borderPalette(program)); i++) {
                assertTrue(i < 600, "Start ends the opening with a fade");
                session.step(start);
            }
            for (int i = 0; i < 4; i++) session.step(null);
            return new Pictures(playing, session.render(), program.frames());
        }
    }
}
