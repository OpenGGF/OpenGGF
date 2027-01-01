package com.openggf.game.coop;

import com.openggf.game.CharacterKey;
import com.openggf.game.GameServices;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestCoopReturns {
    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void besideRetractingSpikesUseTheStationaryLeadersFooting() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "tails", "off", null, null, null);
        var team = new GameplayLaunchTeam(CharacterKey.SONIC, List.of(CharacterKey.TAILS));
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(new CoopLaunch(team, CoopLaunch.CameraRule.P1)::decorate);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 3, 0, settings);
            var roster = CoopRoster.from(GameServices.level().getWorldSession());
            var friend = roster.members().getLast();
            // Hold right into the Carnival Night step. The second player jumps on a
            // regular cadence and takes the slide while the first stays against the wall.
            int recalled = 0;
            int returned = 0;
            for (int tick = 1; tick <= 950; tick++) {
                int jump = tick > 92 && (tick - 93) % 93 < 34 ? 16 : 0;
                GameServices.level().skipPendingInitialTitleCardPresentation();
                TestCoopSharedScreen.step(session, new CoopInputFrame(tick > 2 ? 8 : 0, tick > 16 ? 8 | jump : 0, 0, 0));
                if (tick < 800) continue;
                if (roster.returning(friend) && recalled == 0) recalled = tick;
                if (recalled > 0 && !roster.returning(friend) && returned == 0) {
                    returned = tick;
                    assertEquals(session.player().getCentreX(), friend.getCentreX());
                    assertEquals(0, friend.getXSpeed());
                    assertFalse(friend.getAir());
                }
                assertFalse(friend.getDead() || friend.isHurt());
            }
            assertTrue(recalled > 0);
            assertEquals(CoopReturns.FLIGHT_TICKS, returned - recalled);
        }
    }
}
