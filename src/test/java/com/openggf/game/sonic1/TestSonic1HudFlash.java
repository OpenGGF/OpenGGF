package com.openggf.game.sonic1;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.graphics.RgbaImage;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** HUD_Flash and Map_HUD as drawn pictures, on both releases. */
@RequiresRom(SonicGame.SONIC_1)
class TestSonic1HudFlash {
    @ParameterizedTest
    @CsvSource({"sonic1.rom.path,s1.gen", "sonic1.rev00.rom.path,s1-r0.gen"})
    void labelsFlashRedOnTheLevelFrameCounterOnlyWithoutRings(String property, String name) throws Exception {
        Path rom = Path.of(System.getProperty(property, name));
        assumeTrue(Files.isRegularFile(rom), () -> "Missing original ROM: " + rom);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", null, null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
            session.boot(rom, 0, 0, settings);
            session.step(null);
            var state = GameServices.level().getLevelGamestate();
            state.setTimerFrames(9 * 3600 + 60);
            // The cartridge reads the level's own counter, so a stopped clock must not hold one colour.
            state.pauseTimer();
            for (int frame = 0; frame < 32; frame++) {
                if (frame == 16) state.addRings(1);
                session.step(null);
                RgbaImage picture = session.render();
                boolean red = frame < 16 && (GameServices.level().getFrameCounter() & 8) == 0;
                assertEquals(red, redLabel(picture, 24, 32), "TIME, step " + frame);
                assertEquals(red, redLabel(picture, 40, 40), "RINGS, step " + frame);
                assertEquals(false, redLabel(picture, 8, 40), "SCORE, step " + frame);
            }
        }
    }

    /** Whether the 16-pixel label at x 16 is drawn in the level's red rather than the HUD's yellow. */
    private static boolean redLabel(RgbaImage picture, int top, int width) {
        int red = 0, yellow = 0;
        for (int y = top; y < top + 16; y++) {
            for (int x = 16; x < 16 + width; x++) {
                int argb = picture.argb(x, y), r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF;
                if (r > 180 && g < 60 && b < 60) red++;
                if (r > 180 && g > 180 && b < 90) yellow++;
            }
        }
        assertTrue(red + yellow > width, "the label is drawn");
        return red > yellow;
    }
}
