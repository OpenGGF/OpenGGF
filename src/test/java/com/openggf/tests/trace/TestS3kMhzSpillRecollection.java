package com.openggf.tests.trace;

import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kMhzSpillRecollection {
    @Test
    void swingVineOccupancyPreservesTheSecondRecollection() throws Exception {
        replayThrough(6958, (fixture, index) -> {
            if (index == 6957) assertEquals(1, fixture.sprite().getRingCount(), "first pickup");
            if (index == 6958) assertEquals(2, fixture.sprite().getRingCount(), "second pickup");
        });
    }

    @Test
    void tailsFirstContinuedRideUsesThePreviousCurledVinePressure() throws Exception {
        replayThrough(6963, (fixture, index) -> {
            if (index >= 6961) {
                var tails = com.openggf.game.GameServices.sprites().getSidekicks().getFirst();
                int expected = switch (index) {
                    case 6961 -> 622;
                    case 6962 -> 623;
                    case 6963 -> 625;
                    default -> throw new AssertionError(index);
                };
                assertEquals(expected, tails.getCentreY(), "Tails centre Y at trace frame " + index);
            }
        });
    }

    private void replayThrough(int lastFrame, java.util.function.ObjIntConsumer<HeadlessTestFixture> observe)
            throws Exception {
        Path root = Path.of("src/test/resources/traces/s3k");
        var trace = TraceData.load(root.resolve("mhz_completerun"));
        var meta = trace.metadata();
        TraceReplaySessionBootstrap.prepareConfiguration(trace, meta);
        TraceReplayTestSession.reopenForRecordedTeam(meta);

        HeadlessTestFixture fixture = null;
        try {
            fixture = HeadlessTestFixture.builder()
                    .withZoneAndAct(7, 0)
                    .withEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace))
                    .withHardwareReadinessAdmissionPolicy(HardwareReadinessAdmissionPolicy.RECORDED)
                    .startPosition(meta.startX(), meta.startY()).startPositionIsCentre()
                    .withFreshLevelStartLifecycle()
                    .withRecording(root.resolve("_movies").resolve(meta.sourceBk2()))
                    .withRecordingStartFrame(TraceReplayBootstrap.recordingStartFrameForTraceReplay(trace))
                    .build();
            TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
            var start = TraceReplaySessionBootstrap.applyBootstrap(trace, fixture, -1).replayStart();
            int first = start.startingTraceIndex();
            var previous = first > 0 ? trace.getFrame(first - 1) : null;
            TraceReplaySessionBootstrap.alignFrameCountersForReplayStart(trace, start, previous, trace.getFrame(first));

            for (int index = first; index <= lastFrame; index++) {
                var frame = trace.getFrame(index);
                fixture.beginTraceRow(index, frame.frame());
                var phase = TraceReplayBootstrap.phaseForReplay(trace, previous, frame);
                TraceReplayBootstrap.markVblankStarvedIterationForReplay(previous, frame);
                TraceReplayBootstrap.markIterationHeldIntoNextRowForReplay(frame, trace.getFrame(index + 1));
                TraceReplayFrameClosureDriver.driveS3k(phase,
                        TraceReplayBootstrap.shouldUsePreviousRecordingInputForTraceReplay(trace),
                        fixture::stepFrameFromRecording, fixture::stepFrameFromRecordingUsingPreviousInput,
                        fixture::skipFrameFromRecording, fixture::consumeRecordingFrameInputOnly,
                        fixture::advancePlayableAnimationsOnly, fixture::suppressFirstSidekickAnimationOnce, () -> {});
                observe.accept(fixture, index);
                previous = frame;
            }
            fixture.closeHardwareTimingReplayPrefix(previous.frame());
        } finally {
            if (fixture != null) fixture.abortHardwareTimingReplayRun();
            TestEnvironment.resetAll();
        }
    }
}
