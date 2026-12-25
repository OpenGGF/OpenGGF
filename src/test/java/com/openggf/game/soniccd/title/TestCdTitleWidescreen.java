package com.openggf.game.soniccd.title;

import com.openggf.control.NativeTouchMenu.Tap;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestCdTitleWidescreen {
    @Test
    void movingSceneryLeavesTheNativePictureAndTouchMenuInPlace() throws Exception {
        CdTestMedia.usaCue();
        try {
            TitleFrames normal = capture(320);
            TitleFrames wide = capture(528);
            assertEquals(normal.exitFrame(), wide.exitFrame());
            for (int y = 0; y < 224; y++) {
                assertArrayEquals(row(normal.first(), y), row(wide.first(), y), "title line " + y);
                assertArrayEquals(row(normal.menu(), y), row(wide.menu(), y), "menu line " + y);
            }
            for (int x : new int[]{0, 528 - 16}) {
                assertTrue(moves(wide, x, 0, 88), "moving clouds at " + x);
                assertTrue(moves(wide, x, 160, 224), "moving water at " + x);
            }
        } finally {
            TestEnvironment.resetAll();
        }
    }

    private record TitleFrames(RgbaImage first, RgbaImage later, RgbaImage menu, long exitFrame) { }

    private static int[] row(RgbaImage image, int y) {
        int start = y * image.width() + (image.width() - 256) / 2;
        return Arrays.copyOfRange(image.pixels(), start, start + 256);
    }

    private static boolean moves(TitleFrames frames, int x, int top, int end) {
        for (int y = top; y < end; y++) {
            for (int i = x; i < x + 16; i++) {
                if (frames.first().argb(i, y) != frames.later().argb(i, y)) return true;
            }
        }
        return false;
    }

    private static TitleFrames capture(int width) throws Exception {
        TestEnvironment.resetAll();
        var start = new Bk2FrameInput(0, 0, 0, true, "Start");
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, null, null);
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(disc, new SonicCdGameModule(), 0, 0, settings);
            for (int i = 0; session.loop().getCurrentGameMode() != GameMode.TITLE_SCREEN; i++) {
                assertTrue(i < 600, "reach the title");
                session.step(null);
            }
            var title = (CdTitleScreen) session.loop().getTitleScreenProvider();
            for (int i = 0; title.program() == null || !title.program().acceptsMenuInput(); i++) {
                assertTrue(i < 3000, "reach PRESS START");
                session.step(null);
            }
            for (int i = 0; i < 64; i++) session.step(null);
            RgbaImage first = session.render();
            for (int i = 0; i < 55; i++) session.step(null);
            RgbaImage later = session.render();
            session.step(start);
            for (int i = 0; i < 60; i++) session.step(null);
            int left = (width - 256) / 2;
            assertEquals(Tap.IGNORED, title.tapChoice(left - 1, 187));
            assertEquals(Tap.SELECTED, title.tapChoice(left + 176, 187));
            for (int i = 0; i < 60; i++) session.step(null);
            RgbaImage menu = session.render();
            assertEquals(Tap.CONFIRM_WITH_START, title.tapChoice(left + 120, 187));
            session.step(start);
            for (int i = 0; title.program().exitFlag() == 0; i++) {
                assertTrue(i < 600, "leave the title");
                session.step(null);
            }
            assertEquals(CdProgramFlow.EXIT_BURAM_MANAGER, title.program().exitFlag());
            return new TitleFrames(first, later, menu, title.program().frames());
        }
    }
}
