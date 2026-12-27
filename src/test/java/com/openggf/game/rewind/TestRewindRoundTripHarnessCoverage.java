package com.openggf.game.rewind;

import com.openggf.game.rewind.RewindRoundTripHarness.RoundTripSweepResult;
import com.openggf.game.rewind.coverage.ObjectClasspathScan;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Discriminates identity substitution and arbitrary fixture exemptions from real coverage. */
class TestRewindRoundTripHarnessCoverage {
    private static final String FORCE_ROMLESS = "openggf.rewind.harness.forceRomless";

    @AfterEach
    void resetProperty() {
        System.clearProperty(FORCE_ROMLESS);
    }

    @Test
    void historicalGraphCitationsCannotBeCountedAsEvidence() {
        for (String name : java.util.List.of(
                "com.openggf.game.sonic3k.objects.MhzSwingVineObjectInstance$Segment",
                "com.openggf.game.sonic3k.objects.LbzPipePlugShardInstance",
                "com.openggf.game.sonic3k.objects.CutsceneKnucklesMhz2Instance$Mhz2KnucklesLiftChild")) {
            var result = RewindRoundTripHarness.probeClass(name);
            var unprobed = assertInstanceOf(RoundTripSweepResult.Unprobed.class, result, name);
            assertTrue(unprobed.reason().startsWith("No graph evidence"), unprobed.reason());
            assertThrows(AssertionError.class, () -> RewindRoundTripHarnessCoverage.assertResult(name,
                    new RoundTripSweepResult.GraphCovered(RewindRoundTripHarness.GRAPH_GAPS.get(name))));
        }
    }

    @Test
    void seededRetryRequiresBothParentAndExactlyOneChild() {
        var before = Map.of("parent", 1, "child", 1);
        for (var after : java.util.List.of(Map.of("child", 1), Map.of("child", 2, "parent", 1))) {
            assertEquals(new RoundTripSweepResult.CountMismatch(before, after),
                    RewindRoundTripHarness.seededMismatch(before, after));
        }
        assertNull(RewindRoundTripHarness.seededMismatch(before, before));
    }

    @Test
    void sameCountCannotSubstituteADifferentCoveredObject() {
        var names = new TreeSet<>(RewindRoundTripHarnessCoverage.isolatedClasses());
        names.addAll(RewindRoundTripHarness.declaredGraphCoverage().keySet());
        names.addAll(RewindRoundTripHarness.GRAPH_GAPS.keySet());
        names.remove(names.first());
        names.add("example.UnreviewedObject");
        var discovered = names.stream().map(name -> new ObjectClasspathScan.SourceClass(name, "test")).toList();
        assertThrows(AssertionError.class, () -> RewindRoundTripHarnessCoverage.assertDeclaredClasses(discovered));
    }

    @Test
    void unexpectedUnprobedResultCannotBecomeACoverageExemption() {
        String name = RewindRoundTripHarnessCoverage.isolatedClasses().stream()
                .filter(type -> !RewindRoundTripHarness.romPrerequisiteClasses().contains(type)).findFirst().orElseThrow();
        assertThrows(AssertionError.class, () -> RewindRoundTripHarnessCoverage.assertResult(name,
                new RoundTripSweepResult.Unprobed("capture failed for another reason")));
    }

    @Test
    void absentRomCannotAcceptASuccessfulClassification() {
        System.setProperty(FORCE_ROMLESS, "true");
        String name = RewindRoundTripHarness.romPrerequisiteClasses().iterator().next();
        assertThrows(AssertionError.class, () -> RewindRoundTripHarnessCoverage.assertResult(name,
                new RoundTripSweepResult.Passed()));
    }

    @Test
    void onlyTheDeclaredPrerequisiteReasonIsExempt() {
        System.setProperty(FORCE_ROMLESS, "true");
        String name = RewindRoundTripHarness.romPrerequisiteClasses().iterator().next();
        assertEquals(RewindRoundTripHarnessCoverage.Outcome.PREREQUISITE_UNAVAILABLE,
                RewindRoundTripHarnessCoverage.assertResult(name,
                        new RoundTripSweepResult.Unprobed(RewindRoundTripHarness.MISSING_ROM_REASON)));
        assertThrows(AssertionError.class, () -> RewindRoundTripHarnessCoverage.assertResult(name,
                new RoundTripSweepResult.Unprobed("restore crashed")));
    }

    @Test
    void nativeS1BossComponentsRetainTheirExactCoverageDispositions() {
        String prefix = "com.openggf.game.sonic1.objects.bosses.";
        Map<String, String> graphs = Map.of(
                "GHZBossWreckingBall$NativeComponent", "TestS1GhzBossGraphRewind",
                "FZBossVisualComponent", "TestS1FzBossGraphRewind",
                "S1EggmanVisualComponent",
                "TestS1EggmanNativeComponents#midScriptRewindRecreatesIdentityAndProducesTheSameForwardFramesWithoutRespawn");
        for (var graph : graphs.entrySet()) {
            String name = prefix + graph.getKey();
            assertEquals(graph.getValue(), RewindRoundTripHarness.GRAPH_GAPS.get(name));
            assertEquals(RewindRoundTripHarnessCoverage.Outcome.GRAPH_GAP,
                    RewindRoundTripHarnessCoverage.assertResult(name, RewindRoundTripHarness.probeClass(name)));
            assertFalse(RewindRoundTripHarnessCoverage.isolatedClasses().contains(name));
        }
        String explosion = prefix + "S1BossExplosion";
        assertTrue(RewindRoundTripHarnessCoverage.isolatedClasses().contains(explosion));
        assertFalse(RewindRoundTripHarness.declaredGraphCoverage().containsKey(explosion));
        assertEquals(RewindRoundTripHarnessCoverage.Outcome.ISOLATED,
                RewindRoundTripHarnessCoverage.assertResult(explosion, RewindRoundTripHarness.probeClass(explosion)));
    }

    @Test
    void graphDispositionRetainsItsNamedEvidenceInsteadOfAnIsolatedPass() {
        var graph = RewindRoundTripHarness.declaredGraphCoverage().entrySet().iterator().next();
        assertEquals(RewindRoundTripHarnessCoverage.Outcome.GRAPH,
                RewindRoundTripHarnessCoverage.assertResult(graph.getKey(),
                        new RoundTripSweepResult.GraphCovered(graph.getValue())));
        assertThrows(AssertionError.class, () -> RewindRoundTripHarnessCoverage.assertResult(graph.getKey(),
                new RoundTripSweepResult.Passed()));
    }
}
