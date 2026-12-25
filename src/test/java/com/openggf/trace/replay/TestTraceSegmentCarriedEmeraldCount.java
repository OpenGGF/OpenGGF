package com.openggf.trace.replay;

import com.openggf.game.GameServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.trace.TraceData;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestTraceSegmentCarriedEmeraldCount {
    @Test
    void s2FamilyStandaloneEntryAppliesTheManifestCountWithoutInventingCollectionFlags() throws Exception {
        for (String fixture : new String[] {
                "s2/runs/s2-sonic-tails-complete-emeralds/seg13_arz2",
                "kis2/runs/kis2-full-run-all-emeralds/seg19_mcz1"}) {
            TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
            var state = GameServices.gameState();
            var segment = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces", fixture));
            var trace = TraceData.load(segment);

            assertEquals(0, state.getEmeraldCount());
            var carried = TraceSegmentCarriedStateImport.importAtSegmentEntry(trace, null);

            assertEquals(7, carried.chaosEmeraldCount(), "the prior transition recorded seven");
            assertEquals(7, state.getEmeraldCount(), "Sonic_CheckGoSuper sees the carried count");
            assertTrue(state.getCollectedChaosEmeraldIndices().isEmpty());
        }
    }
}
