package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.sonic1.Sonic1;
import com.openggf.game.sonic1.Sonic1Level;
import com.openggf.game.sonic1.Sonic1ZoneRegistry;
import com.openggf.level.resources.DeferredLevelResourceTracker;
import com.openggf.level.resources.DeferredLevelResourceManifest;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1PreparedLevelLoads {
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
