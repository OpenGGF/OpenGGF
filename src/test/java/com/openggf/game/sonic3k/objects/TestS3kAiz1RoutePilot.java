package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
@Tag("slow-suite")
class TestS3kAiz1RoutePilot {
    @Test
    void act1RouteReachesTheAct2Reload() throws Exception {
        Act1Route.aiz(Act1Route::complete);
    }

    @Test
    void fastDeathRestartReturnsToTheSelectedActAfterTheForestCatchesFire() throws Exception {
        Act1Route.aiz(route -> {
            var level = GameServices.level();
            var mode = SessionManager.getCurrentGameplayMode();
            int zone = level.getCurrentZone(), act = level.getCurrentAct();
            var policy = GameplayRunPolicy.isolatedAct().withFastRestarts();
            mode.beginGameplayRun(policy, zone, act);
            try {
                route.complete(); // The fire has replaced the terrain before the Act 1 signpost.
                assertEquals(act, level.getApparentAct());
                assertNotEquals(act, level.getCurrentAct());
                level.restartCurrentLevelFromStartAfterDeath();
                assertEquals(zone, level.getCurrentZone());
                assertEquals(act, level.getCurrentAct());
                assertEquals(act, level.getApparentAct());
                assertFalse(level.getCheckpointState().isActive());
            } finally {
                mode.endGameplayRun();
            }
        });
    }
}
