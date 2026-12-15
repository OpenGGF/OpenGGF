package com.openggf.tests.trace.runs;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

/**
 * Chain integration test for the committed
 * {@code s1-sonic-complete-withemeralds} run: 34 segments carrying Sonic from
 * GHZ1 to SBZ3 through every special stage the route visits. Drives ONE
 * continuous {@code GameLoop} across the segments via the shared
 * {@link AbstractRunChainTest} base, so the transitions between them -- boundary
 * carry-over, special-stage entry and exit, the presentation bridges -- are
 * exercised rather than skipped.
 *
 * <p>{@link TestS1CompleteEmeraldRunPrefix} checks selected early boundaries.
 * This test also checks the return from each special stage and the terminal
 * sequence. Record a new first mismatch in the trace frontier log.
 */
@RequiresRom(SonicGame.SONIC_1)
class TestS1CompleteEmeraldRunChain extends AbstractRunChainTest {

    private static final Path RUN_DIR = Path.of(
            "src", "test", "resources", "traces", "s1", "runs",
            "s1-sonic-complete-withemeralds");

    /**
     * The whole route, end to end. This is the frontier the run exists to
     * measure; raise nothing and skip nothing to keep it quiet.
     */
    @Test
    void ghz1ToScrapBrainAcrossEverySpecialStage() throws Exception {
        assertChainReplay(RUN_DIR);
    }
}
