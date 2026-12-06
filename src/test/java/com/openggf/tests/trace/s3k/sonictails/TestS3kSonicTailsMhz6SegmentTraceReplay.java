package com.openggf.tests.trace.s3k.sonictails;

import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.AbstractTraceReplayTest;
import com.openggf.trace.TraceData;

import java.nio.file.Path;
import java.util.List;

/**
 * Compared replay of segment {@code mhz_6} of the committed
 * {@code s3k-sonic-tails-complete-emeralds} run -- zone_id 7, act 1,
 * bk2 offset 263465, 4516 rows.
 *
 * <p><b>New frontier harness: expected RED.</b> It was added deliberately, to
 * say WHERE this third S3K route diverges, not as a regression. Nothing is
 * weakened, tolerance-fitted or trimmed to reach a green. The measured stop
 * point and first error for this run are recorded in
 * {@code docs/status/trace-frontier-log.md}.
 */
@RequiresRom(SonicGame.SONIC_3K)
public class TestS3kSonicTailsMhz6SegmentTraceReplay extends AbstractTraceReplayTest {
    @Override protected SonicGame game() { return SonicGame.SONIC_3K; }
    @Override protected int zone() { return 7; }
    @Override protected int act() { return 0; }
    /** {@link S3kHpzEntryArt}: segment dez23_5 completes both modules. */
    @Override
    protected List<ExpectedPendingHardwareWork> expectedPendingHardwareTimingAtTraceEnd(TraceData trace) {
        return List.of(
                expectedPendingHardwareWork(HardwareWorkKind.KOS_MODULE_QUEUE, 486,
                        S3kHpzEntryArt.SMALL_EMERALDS_ROM, S3kHpzEntryArt.SMALL_EMERALDS_FINGERPRINT),
                expectedPendingHardwareWork(HardwareWorkKind.KOS_MODULE_QUEUE, 487,
                        S3kHpzEntryArt.TELEPORTER_ROM, S3kHpzEntryArt.TELEPORTER_FINGERPRINT));
    }
    @Override protected Path traceDirectory() { return Path.of("src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/mhz_6"); }
}
