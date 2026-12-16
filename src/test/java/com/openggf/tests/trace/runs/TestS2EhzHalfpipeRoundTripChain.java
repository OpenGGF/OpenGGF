package com.openggf.tests.trace.runs;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The six segments of {@code s2-ehz-halfpipe-roundtrip} include two
 * checkpoint returns to Emerald Hill 1 and the advance to Emerald Hill 2.
 * One game loop drives all of them. The prefix isolates the first return.
 *
 * <p>The special-stage driver compares both players, the track and the
 * last object pass. That pass can land on a lag-labelled observation.
 * Its player transfers stay pending through the fade. The results setup
 * clears them before the first results interrupt. The second return must
 * also publish the art requested between segments, in order.
 *
 * <p>The stage identity survives the switch into results. Title-card exit
 * can execute a level step in the same iteration, so the input for that
 * step belongs to the returning level. Stock Sonic 2 restores the checkpoint
 * position and clears the rings. Each exit checks live emerald progress.
 *
 * <p>The August investigations are preserved in this file at
 * {@code 831ee6dc39}. For the native queue and load checks see
 * {@code docs/architecture/validation/trace/2026-12-14-five-game-trace-validation.md}.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestS2EhzHalfpipeRoundTripChain extends AbstractRunChainTest {

    private static final Path RUN_DIR = Path.of(
            "src", "test", "resources", "traces", "s2", "runs", "s2-ehz-halfpipe-roundtrip");

    /** One real entry/results/return, stopping after returned segment 2 row 2. */
    @Test
    void ehzHalfpipeFirstReturnLifecyclePrefix() throws Exception {
        assertChainReplayThroughSegmentRow(RUN_DIR, 2, 2);
    }

    @Test
    void ehzHalfpipeRoundTrip() throws Exception {
        auditHeadlessPayloadReleaseAtBoundaries();
        DynamicArtGapJournalEvidence evidence = assertChainReplay(RUN_DIR);
        assertHeadlessPayloadReleased();
        DynamicArtStructuralGapEvidence returnGap =
                evidence.structuralGap("ss_2", "seg3_ehz1");
        assertTrue(returnGap.transitionCountAfterNextArm()
                        > evidence.transitionCountAfterFirstArm(),
                "the real S2 represented-segment -> named-run gap -> next-segment "
                        + "boundary must grow the journal beyond first-arm bootstrap");
        assertTrue(returnGap.transitionCountAfterNextArm()
                        > returnGap.transitionCountAtGapStart(),
                "the real S2 ss_2 -> seg3_ehz1 structural gap must append production art");
        assertTrue(returnGap.lastEdgeOrdinalAfterNextArm()
                        > evidence.lastEdgeOrdinalAfterFirstArm(),
                "the real S2 named-run gap must append a later production edge ordinal");
        assertTrue(returnGap.lastEdgeOrdinalAfterNextArm()
                        > returnGap.lastEdgeOrdinalAtGapStart(),
                "the real S2 ss_2 -> seg3_ehz1 structural gap must advance the edge ordinal");
        assertTrue(returnGap.transitionsAddedAcrossBoundary().stream()
                        .map(transition -> transition.edge())
                        .anyMatch(edge -> edge.movieLogicalFrame()
                                >= returnGap.gapStartMovieLogicalFrame()
                                && edge.movieLogicalFrame()
                                <= returnGap.nextSegmentArmMovieLogicalFrame()),
                "the real S2 named-run boundary must add a production art edge "
                        + "inside its structural gap");
    }

}
