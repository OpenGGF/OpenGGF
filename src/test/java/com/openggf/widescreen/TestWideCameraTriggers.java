package com.openggf.widescreen;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.objects.LbzInvisibleBarrierInstance;
import com.openggf.game.sonic3k.objects.LbzMinibossInstance;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestWideCameraTriggers {
    private static final Bk2FrameInput IDLE = new Bk2FrameInput(0, 0, 0, false, "");
    private static final Bk2FrameInput LEFT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_LEFT, 0, false, "L");
    private static final Bk2FrameInput RIGHT = new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT, 0, false, "R");

    @Test
    void racesAndRecordingsKeepTheVisibleEdgeForScriptedGates() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var mode = TestEnvironment.activeGameplayMode();
        var camera = mode.getCamera();
        var config = SonicConfigurationService.createStandalone();
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH_PIXELS, 800);
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, "EDGE");
        camera.refreshViewportDimensions(config);
        camera.setX((short) 0x3AF8);
        assertEquals(0x3BE8, LevelFrameRuntimeAccess.eventTriggerX(camera));
        assertEquals(0x3BE8, LevelFrameRuntimeAccess.levelLimitX(camera));

        mode.beginSceneRun(GameplayRunPolicy.isolatedAct().withFastRestarts(), Sonic3kZoneIds.ZONE_LBZ, 0, false);
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.eventTriggerX(camera));
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.levelLimitX(camera));
        LevelFrameRuntimeAccess.armEncounterEntry(mode.getLevelManager());
        assertEquals(0x3BE8, LevelFrameRuntimeAccess.eventTriggerX(camera), "a fight the host starts at the boss");
        mode.beginSceneRun(GameplayRunPolicy.isolatedAct().withFastRestarts(), Sonic3kZoneIds.ZONE_LBZ, 0, true);
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.eventTriggerX(camera), "a race keeps its recorded gates");
        mode.endGameplayRun();
        GameplayRunRouting.beginUserRecording(mode.getWorldSession());
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.eventTriggerX(camera));
        assertEquals(0x3AF8, LevelFrameRuntimeAccess.levelLimitX(camera));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void iceCapActTwoStartsWithTheOutdoorColoursInEdge() throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_ICZ, 1, settings);
            session.step(IDLE);
            var background = GameServices.level().getCurrentLevel().getPalette(3);
            // ICZ2_SetOutdoorsPal writes $EEA here. The Act 1 approach uses $CC6.
            assertEquals(0xEEA, PaletteWriteSupport.segaWordFromColor(background.getColor(2)));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void landingInFrontOfRobotnikStartsTheLaunchBaseCollapse() throws Exception {
        var settings = edgeStart(800, 0x3B60, 0x4C0, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_LBZ, 0, settings);
            step(session, IDLE, 200); // Let Robotnik rise before staging the drop from the last lift.
            var player = session.player();
            NativePositionOps.writeXPosResetSubpixel(player, 0x3C20);
            NativePositionOps.writeYPosResetSubpixel(player, 0x180);
            player.setAir(true);
            step(session, RIGHT, 120);
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            assertTrue(events.getLbzEvents().isEndingCollapseActive());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lastLaunchBasePostRestoresTheTowerAndReleasesTheBarrierBeforeTheFight() throws Exception {
        var settings = edgeStart(800, 0x3CC0, 0x1E8, true);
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
        var settings = edgeStart(800, 0x1E40, 0x59C, false);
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

    @ParameterizedTest
    @ValueSource(ints = {528, 800})
    @RequiresRom(SonicGame.SONIC_1)
    void springYardFloorCatchesSonicOnTheRunToEggman(int width) throws Exception {
        var settings = edgeStart(width, 0x2BC8, 0x54D, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), Sonic1ZoneConstants.ZONE_SYZ, 2, settings);
            step(session, RIGHT, 180);
            assertFalse(session.player().getDead());
            assertEquals(0x75, GameServices.gameState().getCurrentBossId());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {528, 800})
    @RequiresRom(SonicGame.SONIC_1)
    void scrapBrainSpringLeadsToFinalZone(int width) throws Exception {
        var settings = edgeStart(width, 0xE74, 0xD0, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), Sonic1ZoneConstants.ZONE_SBZ, 2, settings);
            step(session, IDLE, 60);
            assertEquals(Sonic1ZoneConstants.ZONE_FZ, GameServices.level().getCurrentZone());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {528, 800})
    @RequiresRom(SonicGame.SONIC_2)
    void hillTopCaveRisesFarEnoughToJumpBothSteps(int width) throws Exception {
        var settings = edgeStart(width, 0x1784, 0x590, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_HTZ, 0, settings);
            step(session, RIGHT, 250);
            step(session, IDLE, 2);
            runAndJump(session, RIGHT, 300);
            assertTrue(session.player().getCentreX() > 0x1AF5);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {352, 800})
    @RequiresRom(SonicGame.SONIC_2)
    void hillTopUpperLiftKeepsRisingOnTheReturnTripAndStopsAtTheTop(int width) throws Exception {
        var settings = edgeStart(width, 0x1520, 0x2B0, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_HTZ, 1, settings);
            step(session, RIGHT, 250);
            runAndJump(session, RIGHT, 500);
            step(session, IDLE, 460);
            step(session, LEFT, 42);
            step(session, IDLE, 30);
            runAndJump(session, LEFT, 525);
            step(session, IDLE, 940);
            step(session, LEFT, 53);
            assertFalse(session.player().getDead());
            assertTrue(session.player().getCentreY() < 0x100, "the lift stopped below the upper ledge");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {528, 800})
    @RequiresRom(SonicGame.SONIC_2)
    void hillTopLowerLavaLiftsSonicOutOfThePool(int width) throws Exception {
        var settings = new GameplayCaptureSession.Settings(width, "sonic", "tails", "off", null,
                0x1635, 0x6F0, null, false, false, null, null, false, 90, false, false, "EDGE", "NORMAL");
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), Sonic2ZoneConstants.ZONE_HTZ, 1, settings);
            step(session, RIGHT, 60);
            step(session, IDLE, 60);
            step(session, RIGHT, 10);
            step(session, IDLE, 60);
            assertEquals(0x170A, session.player().getCentreX(), "must fall into the pool before jumping");
            step(session, new Bk2FrameInput(0, AbstractPlayableSprite.INPUT_RIGHT | AbstractPlayableSprite.INPUT_JUMP,
                    1, false, "RA"), 45);
            step(session, RIGHT, 130);
            assertFalse(session.player().getDead());
            assertTrue(session.player().getCentreX() >= 0x1780, "still in the pool");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 528, 800})
    @RequiresRom(SonicGame.SONIC_3K)
    void hydrocityKnucklesReleasesThePlatform(int width) throws Exception {
        var settings = edgeStart(width, 0x3998, 0x62C, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_HCZ, 1, settings);
            step(session, RIGHT, 800);
            assertTrue(session.player().getCentreX() > 0x3B00);
            assertFalse(session.player().isControlLocked());
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 0x3F10, 0x7EC, 0x9A", "4, 0x2910, 0x66C, 0xAB"})
    @RequiresRom(SonicGame.SONIC_3K)
    void hydrocityShipAndFlyingBatteryLaserSurviveTheApproach(int zone, int x, int y, int boss) throws Exception {
        var settings = edgeStart(800, x, y, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), zone, 1, settings);
            step(session, RIGHT, 300);
            assertEquals(boss, GameServices.gameState().getCurrentBossId());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {528, 800})
    @RequiresRom(SonicGame.SONIC_3K)
    void flyingBatteryLastPostRestoresTheBossRoom(int width) throws Exception {
        var settings = edgeStart(width, 0x2CE8, 0x66C, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_FBZ, 1, settings);
            step(session, RIGHT, 60);
            session.player().applyCrushDeath();
            step(session, IDLE, 500);
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            assertEquals(0x2C40, GameServices.camera().getMinX());
            assertEquals(16, events.getFbzEvents().getBossBackgroundStage());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {352, 800})
    @RequiresRom(SonicGame.SONIC_3K)
    void carnivalNightKnucklesArmsTheWaterButton(int width) throws Exception {
        var settings = edgeStart(width, 0x1D00, 0x2E0, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_CNZ, 1, settings);
            step(session, RIGHT, 600);
            var events = (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
            assertTrue(events.getCnzEvents().isWaterButtonArmed());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {528, 800})
    @RequiresRom(SonicGame.SONIC_3K)
    void secondCarnivalNightSceneStartsBeforeThePlayerLands(int width) throws Exception {
        var settings = edgeStart(width, 0x4740, 0x800, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_CNZ, 1, settings);
            step(session, IDLE, 700);
            step(session, RIGHT, 300);
            assertTrue(session.player().getCentreY() < 0x800);
            assertFalse(session.player().isControlLocked());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void launchBaseKeepsTheBoardingLedgeUntilItScrollsOffTheLeft() throws Exception {
        var settings = edgeStart(800, 0x3BB4, 0x62C, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.enableLiveRewind();
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_LBZ, 1, settings);
            var state = S3kRuntimeStates.currentLbz(GameServices.zoneRuntimeRegistry()).orElseThrow();
            var level = GameServices.level();
            runAndJump(session, RIGHT, 200);
            session.render(); // establish the underwater palette before comparing rendered frames
            runAndJump(session, RIGHT, 120);
            assertTrue(state.isDeathEggTerrainSwapApplied(), "tower art should already be in place");
            assertTrue(level.getChunkDescAt((byte) 0, 0x3BBD, 0x640).hasPrimarySolidity());
            int[] crossing = session.render().pixels().clone();
            session.holdLiveRewind(true);
            step(session, IDLE, 120);
            session.holdLiveRewind(false);
            assertFalse(state.isDeathEggTerrainSwapApplied());
            runAndJump(session, RIGHT, 120);
            assertArrayEquals(crossing, session.render().pixels(), "both sides should survive rewinding the swap");
            step(session, RIGHT, 220);
            assertFalse(level.getChunkDescAt((byte) 0, 0x3BBD, 0x640).hasPrimarySolidity());
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void hydrocityWaterDropsAsSonicReachesThePipeExit() throws Exception {
        var settings = edgeStart(800, 0x9C0, 0x620, false);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_HCZ, 0, settings);
            step(session, IDLE, 40);
            assertEquals(0x680, GameServices.water().getWaterLevelY(Sonic3kZoneIds.ZONE_HCZ, 0));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void angelIslandFirstPostIsPastTheAnimatedWaterColour() throws Exception {
        var settings = edgeStart(800, 0x2E0, 0x2BD, true);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_AIZ, 1, settings);
            step(session, IDLE, 40);
            var line = GameServices.level().getCurrentLevel().getPalette(2);
            assertEquals(0xA0E, PaletteWriteSupport.segaWordFromColor(line.getColor(14)));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void iceCapActTwoStopsSonicAtTheEntrance() throws Exception {
        var settings = new GameplayCaptureSession.Settings(800, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_ICZ, 1, settings);
            step(session, LEFT, 120);
            assertEquals(0x750, session.player().getCentreX());
            assertEquals(0x740, LevelFrameRuntimeAccess.eventTriggerX(GameServices.camera()));
        }
    }

    private static void runAndJump(GameplayCaptureSession session, Bk2FrameInput direction, int frames) {
        var jump = new Bk2FrameInput(0, direction.p1InputMask() | AbstractPlayableSprite.INPUT_JUMP, 1, false, "");
        for (int i = 0; i < frames; i++) {
            session.step(i % 50 < 16 ? jump : direction);
        }
    }

    private static void step(GameplayCaptureSession session, Bk2FrameInput input, int frames) {
        for (int i = 0; i < frames; i++) {
            session.step(input);
        }
    }

    private static GameplayCaptureSession.Settings edgeStart(int width, int x, int y, boolean starPost) {
        return new GameplayCaptureSession.Settings(width, "sonic", "", "off", null, x, y, null,
                false, false, null, null, starPost, null, false, false, "EDGE", "NORMAL");
    }
}
