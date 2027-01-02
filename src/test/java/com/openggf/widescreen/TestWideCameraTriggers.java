package com.openggf.widescreen;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.LbzInvisibleBarrierInstance;
import com.openggf.game.sonic3k.objects.LbzMinibossInstance;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestWideCameraTriggers {
    private static final Bk2FrameInput RIGHT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R");

    @Test
    void onlyOrdinaryWidePlayProjectsTheTowerTrigger() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var mode = TestEnvironment.activeGameplayMode();
        var camera = mode.getCamera();
        var config = SonicConfigurationService.createStandalone();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 800);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        camera.refreshViewportDimensions(config);
        camera.setX((short) 0x3AF8);
        assertEquals(0x3BE8, LevelFrameRuntimeAccess.eventTriggerX(camera));

        mode.beginSceneRun(GameplayRunPolicy.isolatedAct().withFastRestarts(), Sonic3kZoneIds.ZONE_LBZ, 0, false);
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.eventTriggerX(camera));
        mode.endGameplayRun();
        GameplayRunRouting.beginUserRecording(mode.getWorldSession());
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.eventTriggerX(camera));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lastLaunchBasePostRestoresTheTowerAndReleasesTheBarrierBeforeTheFight() throws Exception {
        var settings = edgeStart(0x3CC0, 0x1E8, true);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_LBZ, 0, settings);
            session.step(RIGHT);
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            assertTrue(events.getLbzEvents().isEndingCollapseFinished());
            var objects = GameServices.level().getObjectManager();
            assertFalse(objects.activeObjectsOfType(LbzInvisibleBarrierInstance.class).isEmpty());
            for (int i = 0; i < 300 && objects.activeObjectsOfType(LbzMinibossInstance.class).isEmpty(); i++) {
                session.step(RIGHT);
            }
            assertFalse(objects.activeObjectsOfType(LbzMinibossInstance.class).isEmpty());
            assertTrue(objects.activeObjectsOfType(LbzInvisibleBarrierInstance.class).isEmpty());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void runningRightFromTheScrapBrainSignReachesEggmanAcrossTheFalseFloor() throws Exception {
        var settings = edgeStart(0x1E40, 0x59C, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), Sonic1ZoneConstants.ZONE_SBZ, 1, settings);
            var objects = GameServices.level().getObjectManager();
            for (int i = 0; i < 1600 && objects.activeObjectsOfType(Sonic1ScrapEggmanInstance.class).isEmpty(); i++) {
                session.step(RIGHT);
                assertTrue(session.player().getCentreY() <= 0x5C0, "fell into the pit before Eggman appeared");
            }
            assertFalse(objects.activeObjectsOfType(Sonic1FalseFloorInstance.class).isEmpty());
            assertFalse(objects.activeObjectsOfType(Sonic1ScrapEggmanInstance.class).isEmpty());
        }
    }

    private static GameplayCaptureSession.Settings edgeStart(int x, int y, boolean starPost) {
        return new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, x, y, null,
                false, false, null, null, starPost, null, false, false, "EDGE", "NORMAL");
    }
}
