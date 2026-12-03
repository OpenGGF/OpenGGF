package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.objects.NativeLevelExitInternalAccess;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.RecordingFrameDriver;
import com.openggf.trace.replay.runs.RunLevelLoadCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sonic 2 zone/act requests load through the ordinary level path: the S3K fresh
 * title boundary (held players, carried ring count) must not apply, in either
 * the live loop or the headless recording driver.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestGameLoopZoneActHandoffS2 {
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void rootRequestRunsFadeLoadTitleAndFirstInputWithoutExtraPass(boolean wideTeam) throws Exception {
        RootTitleCardPilot.run(SonicGame.SONIC_2, wideTeam);
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
    }

    @ParameterizedTest
    @CsvSource({ "8, 0, 9, 0, 0x0060, 0x04CC, 0x0000, 0x046C", "9, 0, 10, 0, 0x0060, 0x012D, 0x0000, 0x00C8" })
    void zoneActRequestPlacesDestinationPlayersAndResetsRings(
            int fromZone, int fromAct, int toZone, int toAct,
            int playerX, int playerY, int cameraX, int cameraY) throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(fromZone, fromAct).build();
        GameLoop loop = new GameLoop(new InputHandler());
        loop.changeGameModeWithoutRewindBoundary(GameMode.LEVEL);
        var level = SessionManager.getCurrentGameplayMode().getLevelManager();
        level.getLevelGamestate().setRings(42);

        Method doZoneAct = GameLoop.class.getDeclaredMethod(
                "doZoneAct", int.class, int.class, int.class, boolean.class);
        doZoneAct.setAccessible(true);
        doZoneAct.invoke(loop, toZone, toAct, -1, false);

        assertFalse(level.hasPendingFreshLevelTransitionBoundary());
        assertEquals(0, level.getLevelGamestate().getRings());
        assertEquals(playerX, fixture.sprite().getCentreX() & 0xFFFF, "player x");
        assertEquals(playerY, fixture.sprite().getCentreY() & 0xFFFF, "player y");
        assertEquals(cameraX, GameServices.camera().getX() & 0xFFFF, "camera x");
        assertEquals(cameraY, GameServices.camera().getY() & 0xFFFF, "camera y");
    }

    @ParameterizedTest
    @CsvSource({"8, 9, true", "9, 10, true", "8, 9, false"})
    void completedFadePublishesTheCauseOwnedByItsRequest(int source, int destination, boolean advance) {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        HeadlessTestFixture.builder().withZoneAndAct(source, 0).build();
        var mode = SessionManager.getCurrentGameplayMode();
        var level = mode.getLevelManager();
        GameLoop loop = new GameLoop(new InputHandler());
        loop.changeGameModeWithoutRewindBoundary(GameMode.LEVEL);
        var loads = mode.runLevelLoads();
        loads.prime(level);

        if (advance) {
            NativeLevelExitInternalAccess.requestNamedLevelAdvance(
                    level.getObjectManager().getObjectServices(), destination, 0);
        } else {
            level.requestZoneAndAct(destination, 0, true);
        }
        for (int frame = 0; frame < 600 && loads.latest().isEmpty(); frame++) {
            loop.step();
        }

        var receipt = loads.latest().orElseThrow();
        assertEquals(advance ? RunLevelLoadCause.LEVEL_ADVANCE : RunLevelLoadCause.ORDINARY,
                receipt.cause());
        assertEquals(destination, level.getCurrentZone());
        assertEquals(0, level.getCurrentAct());
    }

    @ParameterizedTest
    @CsvSource({"8, 9", "9, 10"})
    void namedAdvancePublishesTheTitleWithoutASecondFade(int source, int destination) {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        HeadlessTestFixture.builder().withZoneAndAct(source, 0).build();
        var mode = SessionManager.getCurrentGameplayMode();
        var level = mode.getLevelManager();
        GameLoop loop = new GameLoop(new InputHandler());
        loop.changeGameModeWithoutRewindBoundary(GameMode.LEVEL);
        loop.step();

        var loads = mode.runLevelLoads();
        loads.prime(level);
        NativeLevelExitInternalAccess.requestNamedLevelAdvance(
                level.getObjectManager().getObjectServices(), destination, 0);

        loop.step();
        assertTrue(mode.getFadeManager().isActive(), "the departing level fades to black");
        assertTrue(loads.latest().isEmpty(), "the destination waits for the outgoing fade");
        for (int frame = 0; frame < 600 && loads.latest().isEmpty(); frame++) {
            loop.step();
        }
        assertEquals(RunLevelLoadCause.LEVEL_ADVANCE, loads.latest().orElseThrow().cause());
        assertEquals(GameMode.TITLE_CARD, loop.getCurrentGameMode());
        assertFalse(mode.getFadeManager().isActive(),
                "PalLoad_Now reveals the title before the first title-card wait");
    }

    @ParameterizedTest
    @CsvSource({ "8, 0, 9, 0, 0x0060, 0x04CC", "9, 0, 10, 0, 0x0060, 0x012D" })
    void recordingDriverLoadsDestinationThroughItsTitleCard(
            int fromZone, int fromAct, int toZone, int toAct,
            int playerX, int playerY) throws Exception {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(fromZone, fromAct).build();
        var level = SessionManager.getCurrentGameplayMode().getLevelManager();
        level.getLevelGamestate().setRings(42);
        level.requestZoneAndAct(toZone, toAct, true);
        RecordingFrameDriver driver = new RecordingFrameDriver(fixture.sprite());

        boolean loaded = false;
        boolean titleCardSeen = false;
        for (int frame = 0; frame < 600; frame++) {
            driver.stepFrame(false, false, false, false, false);
            assertFalse(level.hasPendingFreshLevelTransitionBoundary(), "frame " + frame);
            if (!loaded && level.getCurrentZone() == toZone && level.getCurrentAct() == toAct) {
                loaded = true;
                assertEquals(0, level.getLevelGamestate().getRings());
                assertEquals(playerX, fixture.sprite().getCentreX() & 0xFFFF, "player x");
                assertEquals(playerY, fixture.sprite().getCentreY() & 0xFFFF, "player y");
            }
            titleCardSeen |= loaded && titleCardActive(driver);
            if (titleCardSeen && !titleCardActive(driver)) {
                break;
            }
        }
        assertTrue(loaded, "destination loaded");
        assertTrue(titleCardSeen, "destination title card ran");
    }

    private static boolean titleCardActive(RecordingFrameDriver driver) throws Exception {
        java.lang.reflect.Field field = RecordingFrameDriver.class.getDeclaredField("normalTitleCardActive");
        field.setAccessible(true);
        return field.getBoolean(driver);
    }
}
