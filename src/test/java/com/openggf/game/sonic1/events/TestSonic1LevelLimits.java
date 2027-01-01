package com.openggf.game.sonic1.events;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
