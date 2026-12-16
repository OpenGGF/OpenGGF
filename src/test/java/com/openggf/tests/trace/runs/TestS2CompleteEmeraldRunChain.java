package com.openggf.tests.trace.runs;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

/** One continuous run through all 35 segments, including seven special-stage returns. */
@RequiresRom(SonicGame.SONIC_2)
class TestS2CompleteEmeraldRunChain extends AbstractRunChainTest {

    private static final Path RUN_DIR = Path.of(
            "src", "test", "resources", "traces", "s2", "runs",
            "s2-sonic-tails-complete-emeralds");

    @Test
    void ehz1ToDeathEggAcrossEverySpecialStage() throws Exception {
        assertChainReplay(RUN_DIR);
    }
}
