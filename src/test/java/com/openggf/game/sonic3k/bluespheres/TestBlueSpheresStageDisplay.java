package com.openggf.game.sonic3k.bluespheres;

import com.openggf.game.StageVisit;
import com.openggf.audio.AudioManager;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@RequiresRom(SonicGame.SONIC_3K)
class TestBlueSpheresStageDisplay {
    private final Sonic3kSpecialStageProvider stages = new Sonic3kSpecialStageProvider();
    private S3kBlueSpheresScreen screen;

    @BeforeEach
    void openMenu() throws Exception {
        var rom = TestEnvironment.currentRom();
        screen = new S3kBlueSpheresScreen(rom, new S3kBlueSpheresAssets(RomByteReader.fromRom(rom)),
                stages, mock(AudioManager.class), GameServices.graphics(), false);
        screen.initialize();
        for (int i = 0; i < 2 * S3kBlueSpheresPalette.FADE_FRAMES; i++) screen.step(0, 0);
        press(S3kBlueSpheresTitle.START);
    }

    private void press(int button) {
        screen.step(button, button);
    }

    @Test
    void stageAndResultsFollowTheCharacterSelectedInTheBlueSpheresMenu() {
        press(S3kBlueSpheresTitle.A);
        assertNull(screen.stageDisplay());

        press(S3kBlueSpheresTitle.START);
        assertEquals(NativeMenuScreen.Destination.SPECIAL_STAGE, screen.consumeExit().destination());
        assertEquals(new NativeMenuScreen.StageDisplay(StageVisit.of(StageVisit.Kind.BLUE_SPHERES_LEVEL, "1", false), "Knuckles"), screen.stageDisplay());
        assertEquals(GameMode.BLUE_SPHERES, stages.finishNativeMenuStage(true));
        assertEquals(new NativeMenuScreen.StageDisplay(StageVisit.of(StageVisit.Kind.BLUE_SPHERES_LEVEL, "1", true), "Knuckles"),
                screen.stageDisplay());
    }

    @Test
    void clearingAStageAsSonicLoadsWithinAPhonesMemory() {
        press(S3kBlueSpheresTitle.START);
        assertEquals(NativeMenuScreen.Destination.SPECIAL_STAGE, screen.consumeExit().destination());
        assertEquals("Sonic", screen.stageDisplay().teamName());
        long largest = allocated(() -> stages.finishNativeMenuStage(true));
        // Through the results to the perfect screen, which loads Sonic again.
        for (int frame = 0; frame < 3000 && !screen.phaseName().equals("PERFECT"); frame++) {
            int button = frame % 2 == 0 ? S3kBlueSpheresTitle.START : 0;
            largest = Math.max(largest, allocated(() -> press(button)));
        }
        assertEquals("PERFECT", screen.phaseName());
        for (int frame = 0; frame < 120; frame++) largest = Math.max(largest, allocated(() -> press(0)));
        assertTrue(largest < 32L << 20, "one frame allocated " + (largest >> 20) + " MB");
    }

    private static long allocated(Runnable work) {
        var thread = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long before = thread.getCurrentThreadAllocatedBytes();
        work.run();
        return thread.getCurrentThreadAllocatedBytes() - before;
    }

    @Test
    void singleStageCodeShowsTheNineDigitStageNumberUntilExit() {
        press(S3kBlueSpheresTitle.DOWN);
        long code = S3kBlueSpheresLevels.encodeCode(0, true);
        for (int digit : S3kBlueSpheresLevels.codeDigits(code)) {
            for (int i = 0; i < digit; i++) press(S3kBlueSpheresTitle.DOWN);
            press(S3kBlueSpheresTitle.RIGHT);
        }
        press(S3kBlueSpheresTitle.START);
        press(S3kBlueSpheresTitle.START);
        assertEquals(new NativeMenuScreen.StageDisplay(StageVisit.of(StageVisit.Kind.BLUE_SPHERES_CODE, "000016643", false), "Sonic"),
                screen.stageDisplay());
        assertEquals(GameMode.BLUE_SPHERES, stages.finishNativeMenuStage(false));
        assertNull(screen.stageDisplay());
    }

    @Test
    void widescreenCentersBlueSpheresMenuAndResultsWithoutHorizontalStretch() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                com.openggf.tools.PresentationOffscreenTestContext.requested(), "requires owned surfaceless EGL");
        var settings = new com.openggf.tools.GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        try (var capture = new com.openggf.tools.GameplayCaptureSession(settings)) {
            capture.boot(com.openggf.tests.RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var graphics = GameServices.graphics();
            var rom = GameServices.rom().getRom();
            var localStages = new com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider();
            var localScreen = new S3kBlueSpheresScreen(rom, new S3kBlueSpheresAssets(RomByteReader.fromRom(rom)),
                    localStages, mock(AudioManager.class), graphics, false);
            String outDir = System.getProperty("openggf.test.native.menu.outDir");
            try {
                localScreen.initialize();
                for (int i = 0; i < 2 * S3kBlueSpheresPalette.FADE_FRAMES; i++) localScreen.step(0, 0);
                assertEquals("TITLE", localScreen.phaseName());
                var titleImg = renderBlueSpheres400(graphics, localScreen, outDir, "bluespheres-title-400.png");
                assertCentredWithBlackPillars("TITLE", titleImg);

                // Enter stage, then finish to enter RESULTS_FADE_IN -> RESULTS.
                localScreen.step(S3kBlueSpheresTitle.START, S3kBlueSpheresTitle.START);
                localScreen.step(S3kBlueSpheresTitle.START, S3kBlueSpheresTitle.START);
                assertEquals(NativeMenuScreen.Destination.SPECIAL_STAGE, localScreen.consumeExit().destination());
                assertEquals(GameMode.BLUE_SPHERES, localStages.finishNativeMenuStage(true));
                for (int i = 0; i < 2 * S3kBlueSpheresPalette.FADE_FRAMES; i++) localScreen.step(0, 0);
                assertEquals("RESULTS", localScreen.phaseName());
                var resultsImg = renderBlueSpheres400(graphics, localScreen, outDir, "bluespheres-results-400.png");
                assertCentredWithBlackPillars("RESULTS", resultsImg);
            } finally {
                localScreen.reset();
            }
        }
    }

    private static com.openggf.graphics.RgbaImage renderBlueSpheres400(
            com.openggf.graphics.GraphicsManager graphics, S3kBlueSpheresScreen screen,
            String outDir, String fileName) throws Exception {
        com.openggf.platform.gl.GL.glViewport(0, 0, 400, 224);
        graphics.setViewport(0, 0, 400, 224);
        screen.setClearColor();
        com.openggf.platform.gl.GL.glClear(com.openggf.platform.gl.GL.GL_COLOR_BUFFER_BIT);
        screen.draw();
        graphics.flushScreenSpace();
        com.openggf.platform.gl.GL.glFinish();
        var image = com.openggf.graphics.ScreenshotCapture.captureFramebuffer(400, 224);
        if (outDir != null && !outDir.isBlank()) {
            var dir = java.nio.file.Path.of(outDir);
            java.nio.file.Files.createDirectories(dir);
            com.openggf.graphics.ScreenshotCapture.savePNG(image, dir.resolve(fileName));
        }
        return image;
    }

    private static void assertCentredWithBlackPillars(String phase, com.openggf.graphics.RgbaImage image) {
        int nonBlackCenter = 0;
        for (int y = 0; y < 224; y++) {
            for (int x = 0; x < 40; x++) {
                assertEquals(0xFF000000, image.argb(x, y), phase + " left pillar at " + x + "," + y);
                assertEquals(0xFF000000, image.argb(360 + x, y), phase + " right pillar at " + (360 + x) + "," + y);
            }
            for (int x = 40; x < 360; x++) {
                if (image.argb(x, y) != 0xFF000000) nonBlackCenter++;
            }
        }
        assertTrue(nonBlackCenter > 1000, phase + " centred 320x224 content should be visible (" + nonBlackCenter + " px)");
    }
}
