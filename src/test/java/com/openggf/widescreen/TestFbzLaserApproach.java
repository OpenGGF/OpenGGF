package com.openggf.widescreen;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

@RequiresRom(SonicGame.SONIC_3K)
class TestFbzLaserApproach {
    @ParameterizedTest
    @CsvSource({"800,NATIVE,576", "528,EDGE,428"})
    void skyAboveTheStarPostDoesNotShowTheLasersTilesAsClouds(int width, String drawMode, int left) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "", "off",
                null, 0x2919, 0x66C, null, false, false, null, null, false, null,
                false, false, drawMode, "NORMAL");
        var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false,
                0, 0, false, false, false, false, false, false, "");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_FBZ, 1, settings);
            for (int i = 0; i < 240; i++) session.step(right);
            assertEquals(Sonic3kObjectIds.FBZ2_SUBBOSS, GameServices.gameState().getCurrentBossId());
            var picture = session.render();
            // The room ends just outside the 320px view. Only sky is visible
            // above the star post until the subboss queues PLCKosM_FBZ2Subboss.
            int sky = picture.argb(left + 4, 80);
            for (int y = 32; y < 96; y++) {
                for (int x = left; x < picture.width(); x++) {
                    assertEquals(sky, picture.argb(x, y));
                }
            }
        }
    }
}
