package com.openggf.game.sonic1.events;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestSonic1LevelLimits {
    @Test
    void greenHillLowersTheFloorAtTheNativeCameraEdgeExceptInRecordedRuns() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
        var mode = TestEnvironment.activeGameplayMode();
        var camera = mode.getCamera();
        var config = SonicConfigurationService.createStandalone();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 400);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        camera.refreshViewportDimensions(config);
        var events = GameServices.module().getLevelEventProvider();
        events.initLevel(Sonic1ZoneConstants.ZONE_GHZ, 0);

        // DLE_GHZ1 (_inc/DynamicLevelEvents.asm:91-95), with 40 extra pixels on each side.
        camera.setX((short) 0x1757);
        events.update();
        assertEquals(0x300, camera.getMaxYTarget());
        camera.setX((short) 0x1758);
        events.update();
        assertEquals(0x400, camera.getMaxYTarget());

        mode.beginSceneRun(GameplayRunPolicy.isolatedAct().withFastRestarts(), 0, 0, false);
        events.update();
        assertEquals(0x300, camera.getMaxYTarget());
        mode.endGameplayRun();
        GameplayRunRouting.beginUserRecording(mode.getWorldSession());
        events.update();
        assertEquals(0x300, camera.getMaxYTarget());
        camera.setX((short) 0x1780);
        events.update();
        assertEquals(0x400, camera.getMaxYTarget());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void turningBackAtTheSignpostApproachDoesNotPullTheCameraRight() throws Exception {
        var settings = new GameplayCaptureSession.Settings(528, "sonic", "", "off", null, 0x2400, 0x470);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), Sonic1ZoneConstants.ZONE_GHZ, 0, settings);
            var camera = GameServices.camera();
            camera.setMaxY((short) 0x400); // Start beyond the tunnel with its descent complete.
            camera.updatePosition(true);
            var right = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R");
            var left = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_LEFT, 0, false, "L");
            for (int i = 0; i < 120 && camera.getMinX() == 0; i++) session.step(right);
            assertEquals(camera.getMaxX() - 0x100, camera.getMinX());
            for (int i = 0; i < 60; i++) {
                int x = camera.getX();
                session.step(left);
                assertTrue(camera.getX() - x <= camera.getFastScrollCap(), "camera jumped right on reversal");
            }
            assertEquals(camera.getMinX(), camera.getX());
        }
    }
}
