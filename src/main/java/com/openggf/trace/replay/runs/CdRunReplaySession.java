package com.openggf.trace.replay.runs;

import com.openggf.game.GameModule;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.timetravel.CdTimeZone;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.trace.timing.HardwareTimingSchedule;
import com.openggf.trace.timing.HardwareTimingStreamLoader;
import com.openggf.trace.timing.HardwareTimingReplayPort;
import com.openggf.trace.timing.TraceHardwareTimingBoundaryObserver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Physical BK2 cursor for a Sonic CD run. Its stages use the shared stage
 * admission policy. The caller runs the actual transition owners during a gap
 * and reports when a replacement level's load produced its first iteration.
 */
public final class CdRunReplaySession {
    private final TraceRunManifest manifest;
    private final List<CdStageReplaySession> stages;
    private final HardwareTimingSchedule readiness;
    private HardwareTimingReplayPort readinessPort;
    private GameplayModeContext readinessRuntime;
    private int segment;
    private int movieRow;

    private CdRunReplaySession(TraceRunManifest manifest, List<CdStageReplaySession> stages,
                               HardwareTimingSchedule readiness) {
        this.manifest = manifest;
        this.stages = List.copyOf(stages);
        this.readiness = readiness;
        this.movieRow = firstStage().movieOffset();
    }

    /** Validate the manifest, every stage and the movie spans before stepping the engine. */
    public static CdRunReplaySession prepare(Path runDirectory, Path movie, GameModule host) throws IOException {
        if (!(HostedGameMedia.of(host) instanceof CdHostedMedia media)) {
            throw new IllegalArgumentException("Sonic CD runs require Sonic CD hosted media");
        }
        Path root = runDirectory.toRealPath();
        TraceRunManifest manifest = TraceRunManifest.load(root.resolve("run_manifest.json"));
        if (!"scd".equals(manifest.game()) || !movie.getFileName().toString().equals(manifest.sourceBk2())) {
            throw new IOException("Expected a Sonic CD run manifest and its source BK2");
        }
        manifest.validate(root);
        List<CdStageReplaySession> stages = new ArrayList<>();
        for (TraceRunManifest.Segment member : manifest.segments()) {
            Path directory = root.resolve(member.dir()).toRealPath();
            if (!directory.startsWith(root) || directory.equals(root)) {
                throw new IOException("Sonic CD run segment escapes its directory: " + member.dir());
            }
            if (media.traceStage(directory).movieSha256() == null) {
                throw new IOException("Sonic CD run segment has no source BK2 hash: " + member.dir());
            }
            TraceData trace = TraceData.load(directory);
            var stage = CdStageReplaySession.prepare(trace, movie, host);
            var key = stage.payload().stage();
            if (!member.stageFile().equals(stage.payload().name())
                    || member.bk2FrameOffset() != stage.movieOffset()
                    || member.traceFrameCount() != trace.frameCount()
                    || !member.traceProfile().equals(trace.metadata().traceProfile())
                    || !Objects.equals(manifest.sourceBk2(), trace.metadata().sourceBk2())
                    || !member.zoneId().equals(trace.metadata().zoneId())
                    || member.act() != key.actNumber()) {
                throw new IOException("Sonic CD run segment disagrees with its payload metadata: " + member.dir());
            }
            if (!stages.isEmpty()) {
                validateEdge(manifest.transitions().get(stages.size() - 1),
                        stages.getLast().payload(), stage.payload());
            }
            stages.add(stage);
        }
        if (stages.getLast().movieOffset() + stages.getLast().trace().frameCount()
                != stages.getFirst().movie().getFrameCount()) {
            throw new IOException("Sonic CD run must end on the final BK2 row");
        }
        var readiness = HardwareTimingStreamLoader.loadStageEntries(root, manifest);
        if (!readiness.hasRecordedInput()) {
            throw new IOException("Sonic CD continuous replay requires recorded stage readiness: " + root);
        }
        return new CdRunReplaySession(manifest, stages, readiness);
    }

    /** After standalone bootstrap, start the run-local ordinal namespace. */
    public void installStageReadiness(GameplayModeContext runtime) throws IOException {
        if (readinessPort != null) throw new IllegalStateException("Stage readiness is already installed");
        if (!(runtime.getWorldSession().getDataSource() instanceof CdDiscDataSource disc)) {
            throw new IOException("Recorded stage readiness requires the opened disc");
        }
        for (int i = 0; i < readiness.edges().size(); i++) {
            var edge = readiness.edges().get(i);
            var fingerprint = disc.stageEntryFingerprint(stages.get(i + 1).payload());
            if (!fingerprint.equals(edge.submissionFingerprint())) {
                throw new IOException("CD stage readiness has no matching disc program at ordinal " + edge.ordinal());
            }
        }
        readinessPort = new HardwareTimingReplayPort(runtime.activateRecordedHardwareAdmission());
        readinessPort.install(readiness);
        runtime.setHardwareTimingBoundaryObserver(
                new TraceHardwareTimingBoundaryObserver(readinessPort).stageLoadEntryOnly());
        readinessRuntime = runtime;
    }

    /** The physical movie cursor owns the gap's dedicated readiness latch. */
    public void beginTransitionRow() {
        nextStage();
        if (readinessPort == null) throw new IllegalStateException("Stage readiness is not installed");
        readinessPort.beginRawFrame(movieRow);
    }

    public void verifyStageReadinessComplete() {
        if (!isComplete()) throw new IllegalStateException("Sonic CD run is incomplete");
        if (readinessPort != null) {
            try {
                readinessPort.verifyRunComplete();
            } finally {
                readinessRuntime.setHardwareTimingBoundaryObserver(null);
            }
        }
    }

    private static void validateEdge(TraceRunManifest.Transition edge, CdStagePayload source,
                                     CdStagePayload destination) throws IOException {
        var from = source.stage();
        var to = destination.stage();
        boolean warp = "time_warp".equals(edge.entryKind());
        boolean matchingAct = to.actNumber() == from.actNumber() + (warp ? 0 : 1);
        boolean changedPeriod = CdTimeZone.of(from.period()) != CdTimeZone.of(to.period());
        if (from.zone() != to.zone() || !matchingAct || (warp && !changedPeriod)) {
            throw new IOException("Sonic CD " + edge.entryKind() + " disagrees with " + source + " -> " + destination);
        }
    }

    public CdStageReplaySession firstStage() { return stages.getFirst(); }
    public int movieRow() { return movieRow; }
    public CdStageReplaySession stage() { return stages.get(segment); }
    public CdStageReplaySession destinationStage() { return nextStage(); }
    public boolean isComplete() { return segment == stages.size() - 1 && stage().isComplete(); }

    /**
     * Compare a physical transition row. The destination's row zero compares
     * the iteration already executed by the production load on that row.
     */
    public void consumeTransitionRow(CdStagePayload loaded) throws IOException {
        var next = nextStage();
        readinessPort.verifyStageEntryRow();
        int expectedRow = next.movieOffset();
        if (movieRow > expectedRow) {
            throw new IllegalStateException("Passed the expected Sonic CD destination row " + expectedRow);
        }
        if (loaded != null && loaded != next.payload()) {
            throw new IllegalStateException("Unexpected production load of " + loaded + " at BK2 row "
                    + movieRow + "; expected " + next.payload());
        }
        if (movieRow < expectedRow) {
            if (loaded != null) {
                throw new IllegalStateException("Production loaded " + loaded + " early at BK2 row "
                        + movieRow + "; expected " + next.payload() + " at " + expectedRow);
            }
            movieRow++;
            return;
        }
        if (loaded == null) {
            throw new IllegalStateException("BK2 row " + movieRow + " expected production load of " + next.payload()
                    + " for " + manifest.transitions().get(segment).entryKind());
        }
        next.validateLoadedStage();
        segment++;
    }

    private CdStageReplaySession nextStage() {
        if (isComplete() || !stage().isComplete()) {
            throw new IllegalStateException("Sonic CD replay is outside a transition");
        }
        return stages.get(segment + 1);
    }

    /** Advance the physical cursor after the caller drove and consumed the stage row. */
    public void commitStageRow(CdStageReplaySession.Row row, int input) {
        if (stage().movieOffset() + row.index() != movieRow) {
            throw new IllegalStateException("Sonic CD stage row disagrees with the physical BK2 cursor");
        }
        stage().commitRow(row, input);
        movieRow++;
    }
}
