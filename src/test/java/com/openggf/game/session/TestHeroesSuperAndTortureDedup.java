package com.openggf.game.session;

import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.playable.SuperStateInternalAccess;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.trace.TestTraceFleetTorture;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for M2 (trace torture deduplication) and M3 (Heroes Super shared countdown). */
class TestHeroesSuperAndTortureDedup {

    @Test
    void superStateInternalAccessExposesTeamDrainCountdownAndSuppression() {
        Sonic sonic = new Sonic("sonic", (short) 100, (short) 100);
        Tails tails = new Tails("tails", (short) 100, (short) 100);
        SuperStateController sc1 = sonic.getSuperStateController();
        SuperStateController sc2 = tails.getSuperStateController();
        if (sc1 == null || sc2 == null) {
            return;
        }
        SuperStateInternalAccess.setTeamDrainSuppressed(sc1, false);
        SuperStateInternalAccess.setTeamDrainSuppressed(sc2, true);
        assertFalse(SuperStateInternalAccess.isTeamDrainSuppressed(sc1));
        assertTrue(SuperStateInternalAccess.isTeamDrainSuppressed(sc2));

        SuperStateInternalAccess.setTeamRingDrainCounter(sc1, 3);
        SuperStateInternalAccess.setTeamRingDrainCounter(sc2, 60);
        // Simulate handover: copy active drainer's counter to new leader.
        int activeCounter = SuperStateInternalAccess.getTeamRingDrainCounter(sc1);
        SuperStateInternalAccess.setTeamRingDrainCounter(sc2, activeCounter);
        assertEquals(3, SuperStateInternalAccess.getTeamRingDrainCounter(sc2));
    }

    @Test
    void traceFleetTortureOmitsDedicatedS2LevelSelectFixtures() throws Exception {
        List<String> fixtures = TestTraceFleetTorture.standaloneFixtures();
        Set<String> dedicatedS2 = Set.of(
                "s2/arz", "s2/arz2", "s2/cnz", "s2/cnz2", "s2/cpz", "s2/cpz2",
                "s2/dez_ending", "s2/htz", "s2/htz2", "s2/mcz", "s2/mcz2",
                "s2/mtz", "s2/mtz2", "s2/mtz3", "s2/ooz", "s2/ooz2",
                "s2/scz", "s2/wfz");
        for (String duplicate : dedicatedS2) {
            assertFalse(fixtures.contains(duplicate),
                    "Dedicated S2 level-select fixture must not also run in TestTraceFleetTorture: " + duplicate);
        }
    }
}
