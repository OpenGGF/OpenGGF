package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.Sonic1;
import com.openggf.game.sonic1.Sonic1Level;
import com.openggf.game.sonic1.Sonic1ZoneRegistry;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.DeferredLevelResourceManifest;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1PreparedLevelLoads {
    @Test
    void resultsFadePreparesTheNamedActWithoutConsumingTheRequest() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var manager = GameServices.level();
        var previous = manager.getCurrentLevel();
        int installs = manager.preparedLevelInstallCount();
        manager.requestZoneAndAct(0, 1);
        LevelReloadPreparationAccess.prepareResultsReturn(manager);
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        assertSame(previous, manager.getCurrentLevel());
        assertTrue(manager.consumeZoneActRequest());
        manager.loadZoneAndAct(manager.getRequestedZone(), manager.getRequestedAct());
        assertEquals(1, manager.getCurrentAct());
        assertEquals(installs + 1, manager.preparedLevelInstallCount());
        assertNull(manager.preparedLoads.preparer.pendingPurpose());
    }

    @Test
    void rewindRetiresThePreparedActBeforeASecondDeath() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var manager = GameServices.level();
        var rewind = fixture.gameplayMode().getRewindRegistry();
        var saved = rewind.capture();
        int installs = manager.preparedLevelInstallCount();
        assertTrue(LevelReloadPreparationAccess.prepareCurrentLevelReload(manager));
        PreparedLevelWorkerTestSync.awaitSubmittedWork();
        rewind.restore(saved);
        assertNull(manager.preparedLoads.preparer.pendingPurpose());
        manager.restartCurrentLevelAfterDeath();
        assertEquals(installs, manager.preparedLevelInstallCount());
    }

    @Test
    void greenHillRingsLeavingTheLeftEdgeFallThroughTheClearedColumn() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var level = GameServices.level();
        var stock = (Sonic1Level) level.getCurrentLevel();
        // Green Hill 1, input 1,392. Slot 53 moves to $FFB5 and its bottom sensor
        // reaches 970. Exercise all four probe phases without advancing the level.
        int x = 0xFFB5;
        int wrapped = x % (stock.getMap().getWidth() * stock.getBlockPixelSize());
        assertEquals(-5, com.openggf.physics.ObjectTerrainUtils.checkFloorDist(level, wrapped, 970).distance(),
                "the foreground column reached by wrapping really is solid");
        for (int phase = 0; phase < 4; phase++) {
            var ring = LostRingObjectInstance.forTest(0xFFB9, 960, -1004, 564, phase, 255);
            ring.setServices(level.getObjectManager().getObjectServices());
            ring.updateMovement();
            assertEquals(x, ring.getX());
            assertEquals(962, ring.getY(), "probe phase " + phase);
            assertEquals(588, ring.getYVelForTest(), "probe phase " + phase);
        }
        assertEquals(0, stock.collisionLayoutColumn(0x8000), "the row wraps after 128 columns");
        assertEquals(com.openggf.game.internal.CollisionLayoutColumnWindow.BACKGROUND_HALF,
                stock.collisionLayoutColumn(0x4000), "column 64 starts the background half");
        assertNull(level.getChunkDescAt((byte) 0, -75, 970));
        assertNull(level.getChunkDescAt((byte) 0, x, 970, true));
    }

    @ParameterizedTest
    @CsvSource({"0,2", "1,2", "2,2", "3,2", "4,2", "5,1", "6,0"})
    void isolatedLoadMatchesOrdinaryLoadIncludingCollisionAndLoopFlags(int zone, int act) throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var manager = GameServices.level();
        var source = manager.getCurrentLevel();
        var game = (Sonic1) manager.getGame();
        int index = new Sonic1ZoneRegistry().getLevelDataForZone(zone).get(act).levelIndex();
        var probe = new RunwayBackgroundProbe();
        var before = probe.liveState();
        var prepared = LevelLoadPreparer.submit(game.prepareLevelBuildTask(index, null)).get();
        assertSame(source, manager.getCurrentLevel());
        assertEquals(before, probe.liveState());
        assertEquals(index, prepared.levelIndex());
        assertTrue(game.transitionInputsStillMatch(prepared, DeferredLevelResourceTracker.none()));
        assertFalse(game.transitionInputsStillMatch(prepared, DeferredLevelResourceManifest.EMPTY.newTracker()),
                "a detached clean load must not stand in for a resident layout");
        var installed = (Sonic1Level) game.installPreparedLevel(prepared);
        assertSame(prepared.level(), installed);
        var stock = (Sonic1Level) game.loadLevel(index);
        PreparedLevelAssertions.assertLevelDataEquals(stock, installed);
        for (int y = 0; y < stock.getMap().getHeight(); y++) {
            for (int x = 0; x < stock.getMap().getWidth(); x++) {
                assertEquals(stock.hasLoopFlag(x, y), installed.hasLoopFlag(x, y));
            }
        }
    }
}
