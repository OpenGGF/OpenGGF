package com.openggf.tests.trace.s3k.sonictails;

import com.openggf.game.sonic3k.objects.Sonic3kSpikeObjectInstance;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.AbstractTraceReplayTest;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compared replay of segment {@code aiz_3} of the committed
 * {@code s3k-sonic-tails-complete-emeralds} run -- zone_id 0, act 2,
 * bk2 offset 19775, 8235 rows.
 *
 * <p><b>New frontier harness: expected RED.</b> It was added deliberately, to
 * say WHERE this third S3K route diverges, not as a regression. Nothing is
 * weakened, tolerance-fitted or trimmed to reach a green. The measured stop
 * point and first error for this run are recorded in
 * {@code docs/status/trace-frontier-log.md}.
 */
@RequiresRom(SonicGame.SONIC_3K)
public class TestS3kSonicTailsAiz3SegmentTraceReplay extends AbstractTraceReplayTest {
    @Override protected SonicGame game() { return SonicGame.SONIC_3K; }
    @Override protected int zone() { return 0; }
    @Override protected int act() { return 1; }
    @Override protected Path traceDirectory() { return Path.of("src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/aiz_3"); }

    @Test
    void spikeMakesItsFirstMoveOnRowZero() throws Exception {
        Path tracePath = TraceFixtureRoot.resolve(traceDirectory());
        var trace = TraceData.load(tracePath);
        var metadata = trace.metadata();
        TraceReplaySessionBootstrap.prepareConfiguration(trace, metadata);
        var fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(zone(), act())
                .withEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace))
                .withRecording(tracePath.getParent().resolve(metadata.sourceBk2()))
                .withRecordingStartFrame(TraceReplayBootstrap.recordingStartFrameForTraceReplay(trace))
                .withHardwareReadinessAdmissionPolicy(HardwareReadinessAdmissionPolicy.RECORDED)
                .startPosition(metadata.startX(), metadata.startY())
                .startPositionIsCentre()
                .withFreshLevelStartLifecycle()
                .build();
        try {
            TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
            var start = TraceReplaySessionBootstrap.applyBootstrap(trace, fixture, -1).replayStart();
            var first = trace.getFrame(0);
            assertEquals(0, start.startingTraceIndex());
            TraceReplaySessionBootstrap.alignFrameCountersForReplayStart(trace, start, null, first);

            var spike = fixture.gameplayMode().getLevelManager().getObjectManager().getActiveObjects()
                    .stream()
                    .filter(object -> object instanceof Sonic3kSpikeObjectInstance)
                    .filter(object -> object.getSpawn().x() == 0x340 && object.getSpawn().y() == 0x280)
                    .findFirst().orElseThrow();
            // Obj_Spikes (sonic3k.asm:48970-49015) returns before loc_242CE's first movement.
            assertEquals(0x280, spike.getY(), "setup dispatch only initializes the spike");
            fixture.beginTraceRow(0, first.frame());
            driveScenarioReplayFrame(trace, fixture, TraceReplayBootstrap.phaseForReplay(trace, null, first));
            assertEquals(0x288, spike.getY(), "native row zero records the first eight-pixel step");
        } finally {
            fixture.abortHardwareTimingReplayRun();
            TestEnvironment.resetAll();
        }
    }
}
