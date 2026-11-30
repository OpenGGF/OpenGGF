package com.openggf.trace.replay;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.LevelFrameResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.RecordingFrameDriver;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;
import com.openggf.trace.TraceReplayBootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.IntSupplier;

/**
 * One V5 Sonic CD stage replay. The caller owns the disc, gameplay lifecycle,
 * presentation and driver, and invokes this session once per represented BK2 row.
 */
public final class CdStageReplaySession {
    public enum Admission {
        LOADED_ROW_ZERO, MAIN_LOOP, VBLANK_ONLY, UNSERVICED_VBLANK
    }

    /** Physical input and expected comparison sample are separate observations. */
    public record Row(int index, Bk2FrameInput input, TraceFrame raw, int comparisonIndex,
                      TraceExecutionPhase phase, Admission admission) { }

    private final TraceData trace;
    private final CdHostedMedia.TraceStage stage;
    private final Bk2Movie movie;
    private final TraceVIntServiceCoordinator timing;
    private int nextIndex;
    private Row prepared;

    private CdStageReplaySession(TraceData trace, CdHostedMedia.TraceStage stage, Bk2Movie movie,
                                 TraceVIntServiceCoordinator timing) {
        this.trace = trace;
        this.stage = stage;
        this.movie = movie;
        this.timing = timing;
    }

    /** Validates the stage, timing and complete movie span before a caller loads the stage. */
    public static CdStageReplaySession prepare(TraceData trace, Path moviePath, GameModule host) throws IOException {
        Path directory = trace.sourceDirectory().orElseThrow(
                () -> new IllegalArgumentException("A hosted stage replay needs a V5 trace directory"));
        if (!(HostedGameMedia.of(host) instanceof CdHostedMedia media)) {
            throw new IllegalArgumentException("Sonic CD stage replay requires the Sonic CD hosted-media capability");
        }
        var stage = media.traceStage(directory);
        var metadata = trace.metadata();
        if (!"sonic".equals(metadata.recordedMainCharacter()) || !metadata.recordedSidekicks().isEmpty()) {
            throw new IOException("Sonic CD stage replay requires the stock Sonic team");
        }
        stageEntryBase(trace);
        var timing = TraceVIntServiceCoordinator.open(directory, trace, host);
        if (stage.movieSha256() != null && !stage.movieSha256().equalsIgnoreCase(sha256(moviePath))) {
            throw new IOException("BK2 SHA-256 does not match the trace's source_bk2_sha256: " + moviePath);
        }
        Bk2Movie movie = new Bk2MovieLoader().load(moviePath);
        int offset = trace.metadata().bk2FrameOffset();
        if (offset < 0 || (long) offset + trace.frameCount() > movie.getFrameCount()) {
            throw new IOException("BK2 does not contain the recorded row span at offset " + offset);
        }
        for (int row = 0; row < trace.frameCount(); row++) {
            validateInput(row, trace.getFrame(row), inputMask(movie.getFrame(offset + row)));
        }
        return new CdStageReplaySession(trace, stage, movie, timing);
    }

    public TraceData trace() { return trace; }
    public Bk2Movie movie() { return movie; }
    public int movieOffset() { return trace.metadata().bk2FrameOffset(); }
    public HostedGameMedia.Level level() { return stage.level(); }
    public CdStagePayload payload() { return stage.payload(); }
    public int nextIndex() { return nextIndex; }
    public boolean isComplete() { return nextIndex == trace.frameCount(); }
    public boolean timingObserved() { return timing.recorded(); }

    /**
     * Seeds the existing one-shot counter before the load that executes row zero.
     * Pass the module that will own that load and its verified source.
     */
    public void prepareStageLoad(GameModule loadHost, GameDataSource source) throws IOException {
        CdHostedMedia.requireUsa(source);
        SonicCdGameModule.seedTraceStageLoad(loadHost, stageEntryBase(trace));
    }

    /** Called once after load, before consuming row zero. */
    public void validateLoadedStage() throws IOException {
        var world = SessionManager.getCurrentWorldSession();
        if (world == null) throw new IllegalStateException("Stage replay has no gameplay session");
        CdHostedMedia.requireUsa(world.getDataSource());
        if (!(GameServices.level().getCurrentLevel() instanceof CdLevel loaded) || loaded.payload() != payload()
                || !HostedGameMedia.loadIsFirstTraceRow(GameServices.module())) {
            throw new IllegalStateException("Replay requires the freshly loaded " + payload() + " stage");
        }
    }

    public static int stageEntryBase(TraceData trace) {
        if (trace.frameCount() == 0 || trace.getFrame(0).gameplayFrameCounter() != 1) {
            throw new IllegalStateException("Sonic CD replay row 0 must be the stage's first iteration (levelFrames 1)");
        }
        return TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace);
    }

    /**
     * Prepares admission for the next row. Repeated queries (pause or setup-only
     * retries) keep the same timing decision and physical input.
     */
    public Row prepareNextRow() {
        if (isComplete()) throw new IllegalStateException("The stage trace is complete");
        if (prepared != null) return prepared;
        int index = nextIndex;
        TraceFrame raw = trace.getFrame(index);
        TraceFrame prior = index > 0 ? trace.getFrame(index - 1) : null;
        TraceExecutionPhase phase = TraceReplayBootstrap.phaseForReplay(trace, prior, raw);
        boolean serviced = timing.vBlankServiced(index);
        Admission admission = index == 0 ? Admission.LOADED_ROW_ZERO
                : !serviced ? Admission.UNSERVICED_VBLANK
                : phase == TraceExecutionPhase.VBLANK_ONLY ? Admission.VBLANK_ONLY : Admission.MAIN_LOOP;
        int comparisonIndex = phase == TraceExecutionPhase.FULL_LEVEL_FRAME
                ? CdStageTraceComparison.completedRow(trace, index) : index;
        prepared = new Row(index, movie.getFrame(movieOffset() + index), raw, comparisonIndex, phase, admission);
        return prepared;
    }

    /** Commit only after the matching physical input has actually been consumed. */
    public Row commitRow(Row row, int input) {
        if (row != prepared || row == null) throw new IllegalStateException("Stage replay row was not prepared");
        validateInput(row.index(), row.raw(), input);
        nextIndex++;
        prepared = null;
        return row;
    }

    /**
     * Restore row admission after the caller has restored the engine and its
     * movie driver/input-edge state to the same boundary. Row zero is the
     * already-loaded state in both the original play and a restored play.
     */
    public void rewindAfterRestore(int nextRow) {
        if (nextRow < 0 || nextRow > nextIndex) {
            throw new IllegalArgumentException("CD stage replay rewind is outside the represented rows: " + nextRow);
        }
        timing.rewindToBeforeRow(nextRow);
        nextIndex = nextRow;
        prepared = null;
    }

    /** Drive through the standard recording driver, including its setup-only retry boundary. */
    public Row step(RecordingFrameDriver driver, Runnable beforeGameplay) {
        return step(() -> {
            for (int retries = 0; retries < 4096; retries++) {
                int input = driver.stepFrameFromRecording(beforeGameplay);
                if (driver.getLastFrameResult() != LevelFrameResult.SETUP_ONLY) return input;
            }
            throw new IllegalStateException("Stage replay setup did not admit row " + nextIndex);
        }, driver::skipFrameFromRecording, driver::consumeRecordingFrameInputOnly);
    }

    /** Row dispatch for a caller that decorates the recording driver (e.g. a headless test observer). */
    public Row step(IntSupplier mainLoop, IntSupplier vblank, IntSupplier consumeInputOnly) {
        Row row = prepareNextRow();
        int input = switch (row.admission()) {
            case LOADED_ROW_ZERO, UNSERVICED_VBLANK -> consumeInputOnly.getAsInt();
            case VBLANK_ONLY -> vblank.getAsInt();
            case MAIN_LOOP -> mainLoop.getAsInt();
        };
        return commitRow(row, input);
    }

    private static int inputMask(Bk2FrameInput input) {
        return input.p1InputMask() | (input.p1ActionMask() != 0 ? AbstractPlayableSprite.INPUT_JUMP : 0);
    }

    private static void validateInput(int row, TraceFrame raw, int input) {
        if (input != raw.input()) {
            throw new IllegalStateException(String.format(
                    "Input alignment error at trace row %d: BK2=0x%04X trace=0x%04X", row, input, raw.input()));
        }
    }

    private static String sha256(Path movie) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(Files.newInputStream(movie), digest)) {
                input.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
