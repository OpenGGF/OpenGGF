package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_CNZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_HCZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_ICZ;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kPreparedZoneEntry {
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
