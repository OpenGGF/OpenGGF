package com.openggf.game.sonic3k;

import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.graphics.RgbaImage;
import com.openggf.level.PictureSelection;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kHudInterpolation {
    @ParameterizedTest
    @CsvSource({"DEFAULT, 40", "LEFT_EDGE, 0"})
    void knucklesFirstPanKeepsScoreAndLivesFixed(String anchor, int origin) throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "knuckles", "", "off", null,
                null, null, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, anchor);
            session.enableInterpolation();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_AIZ, 0, settings);
            var camera = GameServices.camera();
            // The 320-pixel window moves inside the stationary picture before the scenery scrolls.
            // Sample both sides of the point where its left margin reaches 40 pixels.
            int tick = 0;
            for (int distance : new int[]{20, 40, 50}) {
                do {
                    assertTrue(tick < 100, "the camera must move past the held margin");
                    session.step(new Bk2FrameInput(tick++, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R"));
                } while (camera.getX() - camera.getMinX() < distance);
                if (distance < 40) assertTrue(CameraPresentationAccess.inset(camera) < 40);
                else assertEquals(40, CameraPresentationAccess.inset(camera));
                assertHud(session, PictureSelection.between(0), origin);
                assertHud(session, PictureSelection.between(.75), origin);
                assertHud(session, PictureSelection.LATEST, origin);
            }
        }
    }

    private static void assertHud(GameplayCaptureSession session, PictureSelection selection, int origin) {
        // S3K publishes the SCORE label with the sprite table and the zero digit separately.
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, false);
        var under = session.render(selection);
        config.setSessionOverride(SonicConfiguration.TRACE_SHOW_GAME_HUD, true);
        var shown = session.render(selection);
        if (selection instanceof PictureSelection.Between) assertEquals("BLENDED", session.lastMotionOutcome());
        assertEquals(origin + 16, firstInkX(under, shown, origin, origin + 64, 8, 24), "SCORE at " + selection);
        assertEquals(origin + 104, firstInkX(under, shown, origin + 64, origin + 120, 8, 24), "zero at " + selection);
        assertEquals(origin + 16, firstInkX(under, shown, origin, origin + 32, 200, 216), "lives icon at " + selection);
        // The initial 3 has a transparent first column in its tile at x=56.
        assertEquals(origin + 57, firstInkX(under, shown, origin + 48, origin + 68, 208, 216), "lives at " + selection);
    }

    private static int firstInkX(RgbaImage under, RgbaImage shown, int left, int right, int top, int bottom) {
        for (int x = left; x < right; x++) {
            for (int y = top; y < bottom; y++) {
                if (under.argb(x, y) != shown.argb(x, y)) return x;
            }
        }
        return -1;
    }
}
