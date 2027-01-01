package com.openggf.level;

import com.openggf.game.BonusStageType;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_CNZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_HCZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_ICZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_SLOT_MACHINE;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_SOZ;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kPreparedZoneEntry {
    @Test
    void slotVisitUsesBothFadesAndKeepsItsReturnStateWithALateWorker() throws Exception {
        assertEquals(visitSlots(true), visitSlots(false));
    }

    private record Visit(int entryTicks, int returnTicks, int x, int y) {}

    private static Visit visitSlots(boolean ready) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "knuckles", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), ZONE_SOZ, 0, settings);
            for (int i = 0; i < 60; i++) session.step(null);
            try (var hold = ready ? null : PreparedLevelWorkerTestSync.holdWorker()) {
                GameServices.level().getLevelGamestate().setRings(49);
                GameServices.level().requestBonusStageEntry(BonusStageType.SLOT_MACHINE);
                int entry = stepThroughFade(session, GameMode.BONUS_STAGE, ready);
                assertEquals(ZONE_SLOT_MACHINE, GameServices.level().getCurrentZone());
                assertEquals(49, GameServices.bonusStage().getSavedState().savedRingCount());
                GameServices.level().getLevelGamestate().setRings(53);
                GameServices.bonusStage().requestExit();
                int back = stepThroughFade(session, GameMode.LEVEL, ready);
                var manager = GameServices.level();
                assertEquals(ZONE_SOZ, manager.getCurrentZone());
                assertEquals(0, manager.getCurrentAct());
                assertEquals(53, manager.getLevelGamestate().getRings());
                assertEquals(53, assertInstanceOf(CheckpointState.class, manager.getCheckpointState()).getSavedRings());
                return new Visit(entry, back, session.player().getCentreX(), session.player().getCentreY());
            } finally {
                PreparedLevelWorkerTestSync.awaitSubmittedWork();
            }
        }
    }

    private static int stepThroughFade(GameplayCaptureSession session, GameMode target, boolean ready) throws Exception {
        var manager = GameServices.level();
        var original = manager.getCurrentLevel();
        int installs = manager.preparedLevelInstallCount();
        boolean submitted = false;
        for (int tick = 1; tick <= 800; tick++) {
            session.step(null);
            var fade = SessionManager.getCurrentGameplayMode().getFadeManager();
            if (!submitted && manager.preparedLoads.preparer.pendingPurpose() == LevelLoadPreparer.Purpose.RELOAD) {
                assertTrue(fade.isActive(), "the decode belongs to the fade");
                if (ready) PreparedLevelWorkerTestSync.awaitSubmittedWork();
                assertSame(original, manager.getCurrentLevel(), "the worker cannot publish the destination");
                submitted = true;
            }
            if (session.loop().getCurrentGameMode() == target && !fade.isActive() && !fade.hasPendingCompletion()) {
                // If the entry worker is still held, the immediate return goes
                // straight to the synchronous load without queuing a second job.
                assertEquals(ready || target == GameMode.BONUS_STAGE, submitted, "decode during fade to " + target);
                assertEquals(installs + (ready ? 1 : 0), manager.preparedLevelInstallCount());
                assertNull(manager.preparedLoads.preparer.pendingPurpose());
                return tick;
            }
        }
        return fail("Failed to reach " + target);
    }

    @Test
    void rewindingBeforeTheFadeRetiresEvenACompletedRespawnBuild() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_HCZ, 0).build();
        var registry = fixture.gameplayMode().getRewindRegistry();
        var manager = GameServices.level();
        var original = manager.getCurrentLevel();
        int installs = manager.preparedLevelInstallCount();
        var checkpoint = registry.capture();
        assertTrue(LevelReloadPreparationAccess.prepareCurrentLevelReload(manager));
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertEquals(LevelLoadPreparer.Purpose.RELOAD, manager.preparedLoads.preparer.pendingPurpose());

        registry.restore(checkpoint);
        assertSame(original, manager.getCurrentLevel());
        assertNull(manager.preparedLoads.preparer.pendingPurpose());
        manager.respawnPlayer();
        assertNotSame(original, manager.getCurrentLevel());
        assertEquals(installs, manager.preparedLevelInstallCount(), "the discarded future cannot serve a later death");
    }

    @Test
    void readyAndLateDecodesProduceTheSameIceCapEntry() throws Exception {
        var prepared = enterIceCap(true);
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        var synchronous = enterIceCap(false);
        PreparedLevelAssertions.assertLevelDataEquals(synchronous, prepared);
    }

    private static Level enterIceCap(boolean ready) throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(ZONE_CNZ, 1).build();
        var manager = GameServices.level();
        var source = manager.getCurrentLevel();
        int installs = manager.preparedLevelInstallCount();
        Level installed;
        try (var hold = ready ? null : PreparedLevelWorkerTestSync.holdWorker()) {
            LevelReloadPreparationAccess.prepareZoneEntry(manager, ZONE_ICZ, 0);
            if (ready) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertSame(source, manager.getCurrentLevel(), "only the transition can publish the build");
            assertEquals(LevelLoadPreparer.Purpose.RELOAD, manager.preparedLoads.preparer.pendingPurpose());
            manager.loadZoneAndActAtFreshTitleCardBoundary(ZONE_ICZ, 0);
            installed = manager.getCurrentLevel();
            assertNotSame(source, installed);
            assertEquals(ZONE_ICZ, manager.getCurrentZone());
            assertEquals(0, manager.getCurrentAct());
            assertTrue(manager.hasPendingFreshLevelTransitionBoundary());
            assertEquals(installs + (ready ? 1 : 0), manager.preparedLevelInstallCount());
        }
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertSame(installed, manager.getCurrentLevel(), "late completion must not replace the synchronous level");
        assertNull(manager.preparedLoads.preparer.pendingPurpose(), "no stale build for the next entry");
        return installed;
    }
}
