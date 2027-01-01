package com.openggf.widescreen;

import com.openggf.game.TitleScreenProvider;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests for GitHub #1190: widescreen SEGA boot screens must extend
 * their backdrop colour to the full screen edges, and Sonic 2's Giant Sonic
 * must run smoothly across the full wide screen without clipping at the 320px
 * centre box while keeping 320px frame-for-frame identical.
 */
@Isolated
class TestSegaScreenWidescreen {
    private static final String OUT_DIR_PROP = "openggf.test.sega.widescreen.outDir";

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2SegaScreenFillsWideBackdropAndRunsSonicOffRealEdges() throws Exception {
        Path rom = RomTestUtils.ensureSonic2RomAvailable().toPath();
        int[] widths = {320, 352, 400, 800};
        List<String> failures = new ArrayList<>();

        for (int width : widths) {
            var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                    null, null, null, null, false, false);
            try (var session = new GameplayCaptureSession(settings)) {
                session.startAtTitle();
                session.boot(rom, 0, 0, settings);
                assertEquals(TitleScreenProvider.State.SEGA_LOGO,
                        session.loop().getTitleScreenProvider().getState(),
                        "Sonic 2 should start in SEGA_LOGO at width " + width);

                int ox = (width - 320) / 2;
                int run1LeftEdgeSonicPixels = 0;
                int run1RightEdgeSonicPixels = 0;
                int run2LeftEdgeSonicPixels = 0;
                int run2RightEdgeSonicPixels = 0;
                boolean savedEntry = false;
                boolean savedLeftExit = false;
                boolean savedRun2Entry = false;
                boolean savedRun2Exit = false;
                boolean recordedBgMismatch = false;

                int maxSteps = width == 320 ? 106 : 120;
                for (int step = 1; step <= maxSteps; step++) {
                    session.step(null);
                    RgbaImage frame = session.render();

                    int topLeft = rgb(frame, 0, 0);
                    int topRight = rgb(frame, width - 1, 0);
                    int centerBg = rgb(frame, ox + 4, 4);
                    if (step == 2) {
                        saveIfRequested("s2-sega-" + width + "-step2.png", frame);
                    }
                    if (!recordedBgMismatch && (topLeft != centerBg || topRight != centerBg)) {
                        failures.add(String.format("S2 SEGA width=%d step=%d margin mismatch: left=#%06X right=#%06X centerBg=#%06X",
                                width, step, topLeft, topRight, centerBg));
                        recordedBgMismatch = true;
                    }

                    // Count Giant Sonic pixels (non-background AND non-black, so black bars cannot spoof Sonic).
                    int leftEdgeSonic = countSonicPixelsInBand(frame, 0, Math.min(32, width), 60, 168, centerBg);
                    int rightEdgeSonic = countSonicPixelsInBand(frame, Math.max(0, width - 32), width, 60, 168, centerBg);

                    if (step <= 35) {
                        if (rightEdgeSonic > 40) {
                            run1RightEdgeSonicPixels = Math.max(run1RightEdgeSonicPixels, rightEdgeSonic);
                            if (!savedEntry) {
                                saveIfRequested("s2-sega-" + width + "-run1-right.png", frame);
                                savedEntry = true;
                            }
                        }
                        if (leftEdgeSonic > 40) {
                            run1LeftEdgeSonicPixels = Math.max(run1LeftEdgeSonicPixels, leftEdgeSonic);
                            if (!savedLeftExit) {
                                saveIfRequested("s2-sega-" + width + "-run1-left.png", frame);
                                savedLeftExit = true;
                            }
                        }
                    } else if (step <= 95) {
                        if (leftEdgeSonic > 40) {
                            run2LeftEdgeSonicPixels = Math.max(run2LeftEdgeSonicPixels, leftEdgeSonic);
                            if (!savedRun2Entry) {
                                saveIfRequested("s2-sega-" + width + "-run2-left.png", frame);
                                savedRun2Entry = true;
                            }
                        }
                        if (rightEdgeSonic > 40) {
                            run2RightEdgeSonicPixels = Math.max(run2RightEdgeSonicPixels, rightEdgeSonic);
                            if (!savedRun2Exit) {
                                saveIfRequested("s2-sega-" + width + "-run2-right.png", frame);
                                savedRun2Exit = true;
                            }
                        }
                    }
                    if (step == maxSteps - 5) {
                        saveIfRequested("s2-sega-" + width + "-revealed.png", frame);
                    }
                    // Verify mid-wipe/end-wipe horizontal stripes span the full wide screen
                    // instead of cutting off at the 320 px centre box (core frame 72 = 72 + leadIn).
                    int leadIn = width == 320 ? 0 : (((width - 320) / 2) + 23) / 32;
                    if (step == 72 + leadIn && ox > 0) {
                        saveIfRequested("s2-sega-" + width + "-wipe.png", frame);
                        int stripePixelsCenter = countSonicPixelsInBand(frame, ox, ox + 16, 72, 152, centerBg);
                        int stripePixelsLeft = countSonicPixelsInBand(frame, 0, Math.min(16, ox), 72, 152, centerBg);
                        int stripePixelsRight = countSonicPixelsInBand(frame, width - Math.min(16, ox), width, 72, 152, centerBg);
                        if (stripePixelsCenter > 40 && (stripePixelsLeft == 0 || stripePixelsRight == 0)) {
                            failures.add(String.format("S2 SEGA wipe stripes clipped to 320px box at width=%d (center=%d left=%d right=%d)",
                                    width, stripePixelsCenter, stripePixelsLeft, stripePixelsRight));
                        }
                    }
                }

                if (run1RightEdgeSonicPixels <= 40) {
                    failures.add("S2 SEGA Run 1 did not enter across real right edge at width " + width);
                }
                if (run1LeftEdgeSonicPixels <= 40) {
                    failures.add("S2 SEGA Run 1 did not exit across real left edge at width " + width);
                }
                if (run2LeftEdgeSonicPixels <= 40) {
                    failures.add("S2 SEGA Run 2 did not enter across real left edge at width " + width);
                }
                if (run2RightEdgeSonicPixels <= 40) {
                    failures.add("S2 SEGA Run 2 did not exit across real right edge at width " + width);
                }

                // Also verify the SEGA screen fades out smoothly with outer margins matching centre backdrop.
                for (int step = 0; step < 210
                        && session.loop().getTitleScreenProvider().getState() == TitleScreenProvider.State.SEGA_LOGO;
                     step++) {
                    session.step(null);
                    if (step % 7 == 0) {
                        RgbaImage fadeFrame = session.render();
                        int topLeft = rgb(fadeFrame, 0, 0);
                        int topRight = rgb(fadeFrame, width - 1, 0);
                        int centerBg = rgb(fadeFrame, ox + 4, 4);
                        if (topLeft != centerBg || topRight != centerBg) {
                            failures.add(String.format("S2 SEGA fade width=%d margin mismatch: left=#%06X right=#%06X centerBg=#%06X",
                                    width, topLeft, topRight, centerBg));
                            break;
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1SegaScreenFillsWideBackdropWithoutBlackBars() throws Exception {
        Path rom = RomTestUtils.ensureSonic1RomAvailable().toPath();
        List<String> failures = new ArrayList<>();
        for (int width : new int[]{320, 400, 800}) {
            var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                    null, null, null, null, false, false);
            try (var session = new GameplayCaptureSession(settings)) {
                session.startAtTitle();
                session.boot(rom, 0, 0, settings);
                for (int i = 0; i < 30; i++) {
                    session.step(null);
                }
                RgbaImage frame = session.render();
                saveIfRequested("s1-sega-" + width + ".png", frame);
                int ox = (width - 320) / 2;
                int centerBg = rgb(frame, ox + 4, 4);
                int topLeft = rgb(frame, 0, 0);
                int topRight = rgb(frame, width - 1, 0);
                if (topLeft != centerBg || topRight != centerBg) {
                    failures.add(String.format("S1 SEGA width=%d margin mismatch: left=#%06X right=#%06X centerBg=#%06X",
                            width, topLeft, topRight, centerBg));
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kSegaScreenFillsWideBackdropWithoutBlackBars() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        List<String> failures = new ArrayList<>();
        for (int width : new int[]{320, 400, 800}) {
            var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                    null, null, null, null, false, false);
            try (var session = new GameplayCaptureSession(settings)) {
                session.startAtTitle();
                session.boot(rom, 0, 0, settings);
                for (int i = 0; i < 40; i++) {
                    session.step(null);
                    session.renderFrame();
                }
                RgbaImage frame = session.render();
                saveIfRequested("s3k-sega-" + width + ".png", frame);
                int ox = (width - 320) / 2;
                int centerBg = rgb(frame, ox + 4, 4);
                int topLeft = rgb(frame, 0, 0);
                int topRight = rgb(frame, width - 1, 0);
                if (topLeft != centerBg || topRight != centerBg) {
                    failures.add(String.format("S3K SEGA width=%d margin mismatch: left=#%06X right=#%06X centerBg=#%06X",
                            width, topLeft, topRight, centerBg));
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * Pal_FadeToBlack and the first Pal_FadeFromBlack VSync show black (sonic3k.asm:4935-4946, 5074-5084);
     * the logo only becomes visible with the first colour step after that.
     */
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kSegaLogoStaysBlackUntilItsFirstFadeStep() throws Exception {
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off",
                null, null, null, null, false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(rom, 0, 0, settings);
            for (int step = 1; step <= 24; step++) {
                session.step(null);
                RgbaImage frame = session.render();
                boolean black = true;
                for (int y = 0; y < 224 && black; y++) {
                    for (int x = 0; x < 320 && black; x++) black = rgb(frame, x, y) == 0;
                }
                assertEquals(step < 24, black, "S3K SEGA screen black at step " + step);
            }
        }
    }

    private static int countSonicPixelsInBand(RgbaImage img, int x0, int x1, int y0, int y1, int bgRgb) {
        int count = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int pixel = rgb(img, x, y);
                if (pixel != bgRgb && pixel != 0x000000) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int rgb(RgbaImage img, int x, int y) {
        return img.argb(x, y) & 0xFFFFFF;
    }

    private static void saveIfRequested(String name, RgbaImage img) throws Exception {
        String outDir = System.getProperty(OUT_DIR_PROP);
        if (outDir == null || outDir.isBlank()) return;
        Path dir = Path.of(outDir);
        Files.createDirectories(dir);
        ScreenshotCapture.savePNG(img, dir.resolve(name));
    }
}
