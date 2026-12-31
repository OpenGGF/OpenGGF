package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindDeterminismAuditor;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestSszTeamArrival {
    @ParameterizedTest
    @CsvSource({"sonic,'tails,knuckles,tails'", "tails,'knuckles,sonic'"})
    void theWholeTeamLeavesTheArrivalBeamAndReplaysAfterRewind(String leader, String followers) throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, leader, followers, "off",
                null, null, null, null, false, false, 4344, null, false, 50, false, false, "NATIVE", "NORMAL");
        try (var game = new GameplayCaptureSession(settings)) {
            game.enableLiveRewind();
            game.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), Sonic3kZoneIds.ZONE_SSZ, 0, settings);
            var level = GameServices.level();
            for (int i = 0; i < 120; i++) game.step(null);
            var team = GameServices.sprites().getRegisteredSidekicks();
            assertEquals(followers.split(",").length, team.size());
            int from = level.getFrameCounter();
            // Extend loc_57D18's twelve-frame delay to each follower in turn.
            for (var follower : team) {
                assertEquals(0x7F00, follower.getCentreX());
                for (int i = 0; i < 12; i++) game.step(null);
                assertEquals(game.player().getCentreX(), follower.getCentreX());
                assertFalse(follower.isHidden(), "the roll out of the beam is drawn, not only the landing");
                assertTrue(follower.getRolling());
            }
            for (int i = 0; i < 64; i++) game.step(null);
            for (var follower : team) {
                assertEquals(SidekickCpuController.State.NORMAL, follower.getCpuController().getState());
                assertFalse(follower.isObjectControlled());
                assertFalse(follower.isControlLocked());
                assertFalse(follower.isHidden());
            }
            int to = level.getFrameCounter();
            var registry = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            var expected = registry.capture();
            game.holdLiveRewind(true);
            for (int i = 0; i < 125 && level.getFrameCounter() > from; i++) game.step(null);
            game.holdLiveRewind(false);
            assertEquals(from, level.getFrameCounter());
            for (int i = 0; i < 125 && level.getFrameCounter() < to; i++) game.step(null);
            assertEquals(to, level.getFrameCounter());
            new RewindDeterminismAuditor(message -> fail(message)).report(from, to, expected, registry.capture());
        }
    }
}
