package com.openggf.game.session;

import com.openggf.game.PhysicsProfile;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.playable.SuperStateInternalAccess;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.trace.TestTraceFleetTorture;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regression tests for M2 (trace torture deduplication) and M3 (Heroes Super shared countdown). */
class TestHeroesSuperAndTortureDedup {

    private static final class StubSuperController extends SuperStateController {
        StubSuperController(AbstractPlayableSprite player) {
            super(player);
        }

        void enterSuperImmediately() {
            assertTrue(activateFromMonitor());
            update(); // updateTransformationAnimation() returns true -> enters SUPER
        }

        @Override protected int getRingDrainInterval() { return 60; }
        @Override protected int getInitialRingDrainCounter() { return 60; }
        @Override protected int getMinRingsToTransform() { return 50; }
        @Override protected boolean hasTransformationEmeralds() { return true; }
        @Override protected PhysicsProfile getSuperProfile() { return PhysicsProfile.SONIC_2_SUPER_SONIC; }
        @Override protected PhysicsProfile getNormalProfile() { return PhysicsProfile.SONIC_2_SONIC; }
        @Override protected void onTransformationStarted() { }
        @Override protected boolean updateTransformationAnimation() { return true; }
        @Override protected void onSuperActivated() { }
        @Override protected void updateSuperPalette() { }
        @Override protected void onRevertStarted() { }
    }

    @Test
    void heroesSuperHandoverPreservesSingleSharedRingDrainCountdown() {
        AtomicInteger sharedRings = new AtomicInteger(50);
        Sonic sonic = new Sonic("sonic", (short) 100, (short) 100) {
            @Override public int getRingCount() { return sharedRings.get(); }
            @Override public void addRings(int delta) { sharedRings.addAndGet(delta); }
        };
        Tails tails = new Tails("tails", (short) 100, (short) 100) {
            @Override public int getRingCount() { return sharedRings.get(); }
            @Override public void addRings(int delta) { sharedRings.addAndGet(delta); }
        };

        StubSuperController sc1 = new StubSuperController(sonic);
        StubSuperController sc2 = new StubSuperController(tails);
        sc1.enterSuperImmediately();
        sc2.enterSuperImmediately();
        assertTrue(sc1.isSuper());
        assertTrue(sc2.isSuper());
        SuperStateInternalAccess.setTeamRingDrainCounter(sc1, 60);
        SuperStateInternalAccess.setTeamRingDrainCounter(sc2, 60);
        SuperStateInternalAccess.setTeamDrainSuppressed(sc1, false);
        SuperStateInternalAccess.setTeamDrainSuppressed(sc2, true);

        // Tick sonic down to 1 frame before drain (60 ticks: 60 -> 0).
        for (int i = 0; i < 60; i++) {
            sc1.update();
            sc2.update();
            assertEquals(50, sharedRings.get(), "no drain before counter goes negative at tick " + i);
            int active = SuperStateInternalAccess.getTeamRingDrainCounter(sc1);
            SuperStateInternalAccess.setTeamRingDrainCounter(sc2, active);
        }
        assertEquals(0, SuperStateInternalAccess.getTeamRingDrainCounter(sc1));
        assertEquals(0, SuperStateInternalAccess.getTeamRingDrainCounter(sc2));

        // Hand over leadership right before the drain tick.
        SuperStateInternalAccess.setTeamDrainSuppressed(sc1, true);
        SuperStateInternalAccess.setTeamDrainSuppressed(sc2, false);

        // Next tick must drain immediately on the new leader (no postponement) and reload to 60.
        sc1.update();
        sc2.update();
        assertEquals(49, sharedRings.get(), "new leader must drain on the exact due frame");
        assertEquals(60, SuperStateInternalAccess.getTeamRingDrainCounter(sc2));

        // Synchronize after drain and switch back immediately: former leader must NOT double-drain.
        int reloaded = SuperStateInternalAccess.getTeamRingDrainCounter(sc2);
        SuperStateInternalAccess.setTeamRingDrainCounter(sc1, reloaded);
        SuperStateInternalAccess.setTeamDrainSuppressed(sc1, false);
        SuperStateInternalAccess.setTeamDrainSuppressed(sc2, true);

        sc1.update();
        sc2.update();
        assertEquals(49, sharedRings.get(), "switching back after drain must not double-drain");
        assertEquals(59, SuperStateInternalAccess.getTeamRingDrainCounter(sc1));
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
