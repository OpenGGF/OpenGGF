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
     *
     * <p>After the hold, loc_3FF0 (sonic3k.asm:5533-5544) waits for a VSync and then writes the next seven
     * colours of Pal_Title, so each block shows one VSync after it is written. The backdrop is colour 0 and
     * the logo's outline is colour 6 of the same block.
     */
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kSegaLogoAndBackdropFollowTheRomPaletteIntoAndOutOfTheLogo() throws Exception {
        // Colours 0 and 6 of Pal_Title, first as the hold leaves them. The last block, black, never reaches
        // CRAM: the first VInt_4 replaces it with the running animation's first palette (:701-703, 5775-5785).
        int[] backdrop = {0xEEE, 0xEEE, 0xEEE, 0xCCC, 0xAAA, 0x888, 0x666, 0x444, 0x222};
        int[] outline = {0xEA6, 0xEA6, 0xEA6, 0xEA6, 0xE84, 0xC84, 0xC62, 0xC62, 0xC40};
        Path rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
        int width = 400;
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                null, null, null, null, false, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.startAtTitle();
            session.boot(rom, 0, 0, settings);
            for (int step = 1; step <= 24; step++) {
                session.step(null);
                RgbaImage frame = session.render();
                boolean black = true;
                for (int y = 0; y < 224 && black; y++) {
                    for (int x = 0; x < width && black; x++) black = rgb(frame, x, y) == 0;
                }
                assertEquals(step < 24, black, "S3K SEGA screen black at step " + step);
            }
            // 22 + 22 fade steps, then the 180-frame hold ends at step 224.
            for (int step = 25; step < 224; step++) session.step(null);
            int outlineX = -1;
            int outlineY = -1;
            for (int i = 0; i < backdrop.length; i++) {
                session.step(null);
                RgbaImage frame = session.render();
                String at = " at step " + (224 + i);
                for (int x : new int[]{0, 44, width - 1}) {
                    assertEquals(segaRgb(backdrop[i]), rgb(frame, x, 4), "backdrop x=" + x + at);
                }
                for (int p = 0; i == 0 && outlineX < 0 && p < width * 224; p++) {
                    if (rgb(frame, p % width, p / width) == segaRgb(outline[0])) {
                        outlineX = p % width;
                        outlineY = p / width;
                    }
                }
                assertEquals(segaRgb(outline[i]), rgb(frame, outlineX, outlineY), "logo outline" + at);
            }
        }
    }

    private static int segaRgb(int word) {
        var colour = new com.openggf.level.Palette.Color();
        colour.fromSegaFormat(new byte[]{(byte) (word >> 8), (byte) word}, 0);
        return (colour.r & 0xFF) << 16 | (colour.g & 0xFF) << 8 | colour.b & 0xFF;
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
