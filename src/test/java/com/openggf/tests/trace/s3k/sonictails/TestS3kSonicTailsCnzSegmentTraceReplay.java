package com.openggf.tests.trace.s3k.sonictails;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.AbstractTraceReplayTest;

import java.nio.file.Path;

/**
 * Compared replay of segment {@code cnz} of the committed
 * {@code s3k-sonic-tails-complete-emeralds} run -- zone_id 3, act 1,
 * bk2 offset 131870, 36644 rows.
 *
 * <p>The standalone replay compares all recorded gameplay fields for this
 * segment. See {@code docs/status/trace-frontier-log.md} for measured results.
 */
@RequiresRom(SonicGame.SONIC_3K)
public class TestS3kSonicTailsCnzSegmentTraceReplay extends AbstractTraceReplayTest {
    @Override protected SonicGame game() { return SonicGame.SONIC_3K; }
    @Override protected int zone() { return 3; }
    @Override protected int act() { return 0; }
    @Override protected Path traceDirectory() { return Path.of("src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/cnz"); }
}
