package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.session.EngineServices;
import com.openggf.sprites.playable.NativeCompetitionRuntimeFixture;
import com.openggf.tests.SingletonResetExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(SingletonResetExtension.class)
class TestRunwayCompetitionClock {
    @Test
    void aNativeTriggerReleasesBothBanksTogetherAndRetryRearmsTheHold() {
        var roster = new NativeCompetitionRuntimeFixture();
        var level = new LevelManager(roster.cameras[0], roster.sprites, GameServices.parallax(),
                GameServices.collision(), GameServices.water(), roster.games[0], EngineServices.current(), roster.world);
        level.resetLevelGamestate(roster.banks[0]);
        roster.banks[0].setTimerFrames(30);
        roster.banks[1].setTimerFrames(70);
        Runnable tick = () -> level.frameRuntimeUpdater.updateLevelState(roster.p1, roster.world);
        tick.run();
        assertEquals(31, roster.banks[0].getTimerFrames());
        assertEquals(71, roster.banks[1].getTimerFrames());

        level.runway.finishTrack(256, 128);
        var approach = level.runway.capture();
        for (int wait = 0; wait < 240; wait++) tick.run();
        assertEquals(31, roster.banks[0].getTimerFrames());
        assertEquals(71, roster.banks[1].getTimerFrames());
        LevelFrameRuntimeAccess.arenaTriggered(level);
        tick.run();
        assertEquals(32, roster.banks[0].getTimerFrames());
        assertEquals(72, roster.banks[1].getTimerFrames());

        level.runway.restoreRetryAct();
        tick.run();
        LevelFrameRuntimeAccess.arenaTriggered(level);
        level.runway.restore(approach);
        tick.run();
        assertEquals(32, roster.banks[0].getTimerFrames());
        assertEquals(72, roster.banks[1].getTimerFrames());
        LevelFrameRuntimeAccess.arenaTriggered(level);
        tick.run();
        assertEquals(33, roster.banks[0].getTimerFrames());
        assertEquals(73, roster.banks[1].getTimerFrames());
    }
}
