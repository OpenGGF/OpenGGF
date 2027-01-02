package com.openggf.tools;

import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.ConfigCatalog;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.sonic3k.bluespheres.S3kBlueSpheresStage;
import com.openggf.game.sonic3k.specialstage.S3kSpecialStageTraceData;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageDataLoader;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

class TestSonic3kSpecialStageDisplays {
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void filmsARecordedSuperEmeraldThroughTheExitSpinWithoutChangingTheStage() throws Exception {
        var directory = Path.of("src/test/resources/traces/s3k/runs/s3k-knuckles-complete-superemeralds/ss_10");
        var trace = S3kSpecialStageTraceData.load(directory);
        try (var boot = new HeadlessGameBoot(800, 224, 800, 224)) {
            var config = GameServices.configuration();
            config.clearSessionOverrides();
            var team = SpecialStageRecording.team(directory);
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, team.getFirst());
            config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, team.getLast());
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
            var stage = (Sonic3kSpecialStageProvider) GameServices.module().getSpecialStageProvider();
            try (var run = new SpecialStageRecording(directory, stage)) {
                assertTrue(stage.getManager().isSuperEmeraldMode());
                int seen = 0;
                for (int row = 0; row <= run.finishRow() && !stage.isFinished(); row++) {
                    long now = row * 1_000_000_000L / 60;
                    stage.displayClock(() -> now);
                    run.step();
                    if (run.loading() || row >= trace.frameCount() || trace.getFrame(row).lag()) continue;
                    var expected = trace.getFrame(row);
                    var actual = stage.getManager().captureComparisonState();
                    assertEquals(expected.animFrame(), actual.animFrame());
                    assertEquals(expected.spheresLeft(), actual.spheresLeft());
                    assertEquals(expected.ringCount(), actual.ringsCollected());
                    int bit = 1 << actual.animFrame();
                    if ((seen & bit) != 0) continue;
                    seen |= bit;
                    long before = run.state();
                    for (int width : new int[]{320, 800}) {
                        stage.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(width));
                        for (String choice : ConfigCatalog.meta(stage.displaySetting()).choices()) {
                            config.setSessionOverride(stage.displaySetting(), choice);
                            stage.draw();
                            GameServices.graphics().flush();
                            assertEquals(before, run.state(), choice + " changed the stage at row " + row);
                        }
                    }
                }
                assertEquals(23, Integer.bitCount(seen));
                assertTrue(stage.isFinished());
                assertTrue(stage.isEmeraldCollected());
            } finally {
                stage.reset();
                config.clearSessionOverrides();
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void aBlueSpheresGameCanSwitchWhilePausedRewindAndLeaveDuringAnOpening() throws Exception {
        var config = GameServices.configuration();
        try (var boot = new HeadlessGameBoot(800, 448, 400, 224)) {
            config.clearSessionOverrides();
            config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
            var stage = (Sonic3kSpecialStageProvider) GameServices.module().getSpecialStageProvider();
            // The preceding level's black fade normally ends before the menu launches Blue Spheres.
            var graphics = GameServices.graphics();
            graphics.getFadeManager().cancel();
            graphics.clearPaletteFadePresentation();
            PaletteUploadPresentation.release(graphics);
            var rom = GameServices.rom().getRom();
            var level = S3kBlueSpheresStage.build(rom, new Sonic3kSpecialStageDataLoader(rom), new int[]{0, 1, 2, 3});
            stage.armBlueSpheres(level, PlayerCharacter.KNUCKLES, (cleared, rings) -> GameMode.BLUE_SPHERES);
            try {
                stage.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(400));
                GameServices.camera().setX((short) 0);
                GameServices.camera().setY((short) 0);
                var clock = new long[1];
                stage.displayClock(() -> clock[0] += 2_000_000);
                stage.initializeStage(0);
                for (int i = 0; i < 100; i++) stage.update();
                assertTrue(stage.getManager().isBlueSpheresStage());
                stage.displayPaused(true);
                assertArrayEquals(picture(stage, "ORIGINAL"), picture(stage, "3D_HIGH"),
                        "the original stays while 3D opens");
                stage.reset(); // the first painter still owns unfinished steps
                assertEquals(GL_NO_ERROR, glGetError());
                stage.initializeStage(0);
                for (int i = 0; i < 100; i++) stage.update();
                stage.displayPaused(true);
                // The ring animation carries on across visits. Compare this visit's paused picture.
                byte[] original = picture(stage, "ORIGINAL");
                byte[] high;
                int waited = 0;
                while (Arrays.equals(original, high = picture(stage, "3D_HIGH"))) {
                    assertTrue(++waited < 15, "the ball never appeared");
                }
                assertTrue(waited >= 2);
                int[] floor = PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 3);
                assertNotEquals(floor[8], floor[12], "the checkerboard is visible");
                assertArrayEquals(original, picture(stage, "ORIGINAL"));
                byte[] low = picture(stage, "3D_LOW");
                byte[] medium = picture(stage, "3D_MEDIUM");
                assertFalse(Arrays.equals(high, low));
                assertFalse(Arrays.equals(low, medium));
                assertFalse(Arrays.equals(medium, high));
                clock[0] += 2_000_000_000L;
                assertArrayEquals(high, picture(stage, "3D_HIGH"));
                rewind(stage, stage.rewindAdapter().orElseThrow(), high);
            } finally {
                stage.reset();
                stage.disarmBlueSpheres();
                config.clearSessionOverrides();
            }
        }
    }

    private static <T> void rewind(Sonic3kSpecialStageProvider stage, RewindSnapshottable<T> rewind, byte[] expected) {
        T atRest = rewind.capture();
        stage.displayPaused(false);
        stage.handleInput(1, 1);
        for (int i = 0; i < 12; i++) {
            stage.update();
            picture(stage, "3D_HIGH");
        }
        assertFalse(Arrays.equals(expected, picture(stage, "3D_HIGH")));
        rewind.restore(atRest);
        stage.displayPaused(true);
        assertArrayEquals(expected, picture(stage, "3D_HIGH"));
    }

    private static byte[] picture(Sonic3kSpecialStageProvider stage, String display) {
        GameServices.configuration().setSessionOverride(stage.displaySetting(), display);
        assertEquals(!"ORIGINAL".equals(display), stage.smooth());
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        stage.draw();
        GameServices.graphics().flush();
        assertEquals(GL_NO_ERROR, glGetError());
        try (var grabber = new GlReadPixelsGrabber(800, 448)) {
            return grabber.grab();
        }
    }
}
