package com.openggf.tests.trace.s3k.sonictails;

import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.tests.trace.AbstractTraceReplayTest;
import com.openggf.trace.TraceData;

import java.util.List;

/**
 * Declared terminal handoff for Sonic and Tails MHZ leaves that end inside the
 * Hidden Palace destination's initial presentation.
 *
 * <p>The destination's initial object pass runs {@code Obj_HPZSSEntryControl}
 * (sonic3k.asm:197849-197855), which queues {@code ArtKosM_HPZSmallEmeralds}
 * and then {@code ArtKosM_Teleporter}. Each recording ends before
 * {@code LevelLoop} services either module. The run's next segment completes
 * both, in this order, on its first post-object rows.
 */
abstract class S3kHpzEntryArtHandoff extends AbstractTraceReplayTest {
    private static final int ART_KOSM_HPZ_SMALL_EMERALDS = 0x1759AC;
    private static final int ART_KOSM_TELEPORTER = 0x17588A;

    /** Ordinal of the small-emerald module in the run's recorded FIFO. */
    protected abstract long hpzSmallEmeraldsOrdinal();

    @Override
    protected final List<ExpectedPendingHardwareWork> expectedPendingHardwareTimingAtTraceEnd(
            TraceData trace) {
        long ordinal = hpzSmallEmeraldsOrdinal();
        return List.of(
                expectedPendingHardwareWork(HardwareWorkKind.KOS_MODULE_QUEUE, ordinal,
                        ART_KOSM_HPZ_SMALL_EMERALDS,
                        "sha256:7693aa6df865bad1e27dc781a64428c71c6427766abb35b721e6342ae5ccac05"),
                expectedPendingHardwareWork(HardwareWorkKind.KOS_MODULE_QUEUE, ordinal + 1,
                        ART_KOSM_TELEPORTER,
                        "sha256:6598bb4ec93bc788f02876934a8a78f511402ed38bc7bf0e5715e24bae2eefca"));
    }
}
