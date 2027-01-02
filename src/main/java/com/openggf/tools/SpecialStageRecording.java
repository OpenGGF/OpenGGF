package com.openggf.tools;

import com.openggf.LevelFrameContext;
import com.openggf.LevelFrameStep;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.SpecialStageInputMapper;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageIntro;
import com.openggf.game.sonic3k.specialstage.S3kSpecialStageTraceData;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.game.soniccd.special.CdSpecialStageEntry;
import com.openggf.game.soniccd.special.CdSpecialStageProvider;
import com.openggf.game.soniccd.special.CdSpecialStageSession;
import com.openggf.trace.SpecialStageRunObjectsPassBinder;
import com.openggf.trace.SpecialStageRunObjectsPassBinder.CompletedPass;
import com.openggf.trace.SpecialStageTraceData;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.TraceSegmentCarriedStateImport;
import com.openggf.trace.replay.runs.CdRunReplaySession;
import com.openggf.trace.replay.runs.SpecialStageRecordedPassPacing;
import com.openggf.trace.timing.HardwareTimingReplayPort;
import com.openggf.trace.timing.HardwareTimingStreamLoader;
import com.openggf.trace.timing.TraceHardwareTimingBoundaryObserver;

import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;
import java.util.zip.CRC32;

/**
 * One row per video frame. After the normal standalone stage selection, only recorded
 * controller input and pacing reach the stage. Drawing and checksums read it independently.
 */
final class SpecialStageRecording implements AutoCloseable {
    private final Bk2Movie movie;
    private final SpecialStageProvider provider;
    private final int offset, finishRow, revealRow;
    private final IntUnaryOperator advance;
    private HardwareTimingReplayPort timing;
    private int next;

    /** @param directory a folder with {@code metadata.json}; its BK2 lies beside it or one folder up */
    SpecialStageRecording(Path directory, SpecialStageProvider provider) throws IOException {
        this.provider = provider;
        var metadata = TraceMetadata.load(directory.resolve("metadata.json"));
        offset = metadata.bk2FrameOffset();
        if (provider instanceof CdSpecialStageProvider cd) {
            if (!"scd_special_stage".equals(metadata.traceProfile())) throw new IOException("Expected a CD special stage");
            movie = null;
            revealRow = 0;
            finishRow = metadata.traceFrameCount() - 1 + CdSpecialStageSession.FRAMES_PER_UPDATE - 1;
            cd.begin(CdSpecialStageEntry.normal(metadata.specialStageIndex(), 0));
            advance = cdFrames(cd, CdRunReplaySession.specialStageRows(directory, cd.session(), this::pad));
            return;
        }
        Path bk2 = directory.resolve(metadata.sourceBk2());
        if (!Files.exists(bk2)) bk2 = directory.toAbsolutePath().getParent().resolve(metadata.sourceBk2());
        movie = new Bk2MovieLoader().load(bk2);
        if (provider instanceof Sonic3kSpecialStageProvider spheres) {
            var trace = S3kSpecialStageTraceData.load(directory);
            revealRow = trace.firstInteractiveFrame();
            // The segment ends just before loc_853E (sonic3k.asm:10809-10824). Keep taking
            // input from the same movie through the stage's own sixty-frame exit spin.
            finishRow = Math.min(movie.getFrameCount() - offset - 1, trace.frameCount() + 60);
            advance = spheres(directory, trace, spheres);
        } else {
            var trace = load(directory);
            revealRow = 0;
            finishRow = trace.stageFinishedObservedFrame().orElse(trace.frameCount() - 1);
            advance = halfpipe(trace);
        }
    }

    /** A tour drives the normal stage, even on 1 and 6 where the disc would play a demo. */
    SpecialStageRecording(int number, CdSpecialStageProvider cd, ToIntFunction<CdSpecialStageSession> driver)
            throws IOException {
        provider = cd;
        movie = null;
        offset = revealRow = 0;
        finishRow = Integer.MAX_VALUE;
        cd.begin(driver == null || number == 8 ? SpecialStagePilot.entry(number)
                : CdSpecialStageEntry.normal(number - 1, 0));
        advance = cdFrames(cd, row -> pad(driver == null
                ? SpecialStagePilot.pad(cd.session().stage()) : driver.applyAsInt(cd.session())));
    }

    private static IntUnaryOperator cdFrames(CdSpecialStageProvider cd, IntConsumer frame) {
        var stage = cd.session().stage();
        return row -> {
            int before = stage.updates();
            frame.accept(row);
            return stage.updates() - before;
        };
    }

    private void pad(int held) {
        provider.handleInput(held, 0); // ReadController finds the press when it latches the pad.
        provider.update();
    }

    private IntUnaryOperator spheres(Path directory, S3kSpecialStageTraceData trace,
                                     Sonic3kSpecialStageProvider stage) throws IOException {
        var entry = TraceSegmentCarriedStateImport.importAtSpecialStageEntry(
                TraceSegmentCarriedStateImport.resolve(directory, trace.metadata()));
        stage.initializeStage(entry.stageIndex(), SpecialStageStartupPolicy.TRACE_ACCURATE,
                entry.superEmeraldSet() ? EmeraldRewardKind.SUPER_EMERALD : EmeraldRewardKind.CHAOS_EMERALD);
        if (revealRow == 0) stage.completeEntryWhiteOut();
        var mode = SessionManager.getCurrentGameplayMode();
        var schedule = HardwareTimingStreamLoader.load(directory, trace.metadata());
        if (schedule.hasRecordedInput()) {
            timing = new HardwareTimingReplayPort(mode.activateRecordedHardwareAdmission());
            timing.install(schedule);
            mode.setHardwareTimingBoundaryObserver(new TraceHardwareTimingBoundaryObserver(timing));
        }
        var context = LevelFrameContext.from(mode);
        return row -> {
            // Poll through Pal_FadeToWhite. The last sample survives the masked load.
            if (row < revealRow) {
                if (stage.isEntryFadeToWhiteActive()) update(row);
                return 0;
            }
            if (row < trace.frameCount() && trace.getFrame(row).lag()) return 0;
            if (timing != null) timing.beginRawFrame(row);
            mode.plcFrameLifecycle().runLogicalIteration(() -> { }, frame -> {
                LevelFrameStep.executeHardwareTimedObjectScan(context, frame, PlcLifecyclePhase.SPECIAL_STAGE,
                        () -> update(row));
                return null;
            });
            return 1;
        };
    }

    private IntUnaryOperator halfpipe(SpecialStageTraceData trace) throws IOException {
        int finish = trace.stageFinishedObservedFrame().orElse(-1);
        var passes = new SpecialStageRunObjectsPassBinder(trace.runObjectsEndSnapshots(), trace.frameCount(),
                row -> !trace.getFrame(row).lag() || row == finish, offset, movie.getFrames());
        int firstLag = 0;
        while (!trace.getFrame(firstLag).lag()) firstLag++;
        int entryRow = firstLag - Sonic2SpecialStageIntro.PRE_ROLL_FRAMES;
        int pacedRow = trace.runObjectsEndSnapshots().stream()
                .filter(pass -> Long.decode(String.valueOf(pass.fields().get("started_at_input_sample"))) != 0)
                .mapToInt(pass -> pass.frame()).min().orElseThrow();
        provider.initializeStage(trace.metadata().specialStageIndex(), SpecialStageStartupPolicy.TRACE_ACCURATE);
        provider.setLagCompensation(0);
        return row -> {
            boolean lag = trace.getFrame(row).lag();
            List<CompletedPass> now = passes.passesForObservation(row);
            if (row < pacedRow) {
                boolean update = !lag && row >= entryRow;
                run(lag, () -> {
                    if (update) update(row);
                });
                return update ? 1 : 0;
            }
            var pacing = SpecialStageRecordedPassPacing.forObservation(movie, now, row);
            run(lag && now.isEmpty(), () -> {
                for (int i = 0; i < pacing.passCount(); i++) {
                    pacing.runPass(i, provider);
                    pacing.afterPass(i);
                }
            });
            return now.size();
        };
    }

    /** A stage recorded inside a longer run opens with the art transfers its level left unfinished. */
    private static SpecialStageTraceData load(Path directory) throws IOException {
        Path run = directory.toAbsolutePath().getParent().resolve("run_manifest.json");
        if (!Files.exists(run)) return SpecialStageTraceData.load(directory);
        for (var segment : TraceRunManifest.load(run).segments()) {
            if (segment.dir().equals(directory.getFileName().toString())) {
                return SpecialStageTraceData.load(directory, segment.dynamicArtInitialLedgerDescriptors());
            }
        }
        throw new IOException(run + " does not list " + directory.getFileName());
    }

    static List<String> team(Path directory) throws IOException {
        var metadata = TraceMetadata.load(directory.resolve("metadata.json"));
        return List.of(metadata.mainCharacter() == null ? "sonic" : metadata.mainCharacter(),
                String.join(",", metadata.recordedSidekicks()));
    }

    int finishRow() {
        return finishRow;
    }

    boolean loading() {
        return next <= revealRow;
    }

    /** Play the next row. Returns how many updates the stage ran. */
    int step() {
        return advance.applyAsInt(next++);
    }

    @Override public void close() {
        if (timing != null) {
            SessionManager.getCurrentGameplayMode().setHardwareTimingBoundaryObserver(null);
            if (provider.isFinished() || next > finishRow) timing.verifyRunComplete();
        }
    }

    private void update(int row) {
        int at = offset + row;
        var input = SpecialStageInputMapper.map(RecordedInputSnapshots.fromBk2(movie.getFrame(at),
                at == 0 ? null : movie.getFrame(at - 1)));
        provider.handleInput(input.p1Held(), input.p1Pressed());
        provider.handlePlayer2Input(input.p2Held(), input.p2Logical());
        provider.update();
    }

    private void run(boolean lag, Runnable body) {
        PlcLifecyclePhase phase = lag ? PlcLifecyclePhase.LAG : provider.specialStagePlcLifecyclePhase();
        SessionManager.getCurrentGameplayMode().plcFrameLifecycle().runLogicalIteration(() -> { }, frame -> {
            frame.claim(phase);
            body.run();
            frame.prepareAfterLoop(phase);
            return null;
        });
    }

    /** The rewind state, except the diagnostics' wall clock and pictures outside CD's native screen. */
    long state() {
        CRC32 sum = new CRC32();
        add(sum, provider.rewindAdapter().orElseThrow().capture());
        return sum.getValue();
    }

    private void add(CRC32 sum, Object value) {
        switch (value) {
            case null -> sum.update(0);
            case CdSpecialStageSession ignored -> { } // live owner token, followed by its immutable snapshot
            // CD includes three full floor buffers in each snapshot. Keep the cartridge checksums stable.
            case byte[] bytes when provider instanceof CdSpecialStageProvider -> sum.update(bytes);
            case Number number -> number(sum, value instanceof Double d ? Double.doubleToLongBits(d)
                    : value instanceof Float f ? Float.floatToIntBits(f) : number.longValue());
            case Boolean flag -> sum.update(flag ? 1 : 2);
            case Character letter -> number(sum, letter);
            case String text -> sum.update(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            case Enum<?> name -> add(sum, name.name());
            case Iterable<?> many -> many.forEach(one -> add(sum, one));
            case Map<?, ?> map -> map.entrySet().stream().sorted(java.util.Comparator.comparing(e -> String.valueOf(e.getKey())))
                    .forEach(e -> { add(sum, String.valueOf(e.getKey())); add(sum, e.getValue()); });
            case Object array when array.getClass().isArray() -> {
                for (int i = 0; i < Array.getLength(array); i++) add(sum, Array.get(array, i));
            }
            default -> fields(sum, value);
        }
    }

    private void fields(CRC32 sum, Object value) {
        if (!value.getClass().getName().startsWith("com.openggf.")) {
            throw new IllegalStateException("Cannot checksum " + value.getClass());
        }
        for (Class<?> type = value.getClass(); type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getName().startsWith("diagnosticWall")) continue;
                if (type.getEnclosingClass() == CdSpecialStageProvider.class && field.getName().equals("contacts")) continue;
                if (type.getEnclosingClass() == CdSpecialStageSession.class && field.getName().equals("sides")) continue;
                try {
                    field.setAccessible(true);
                    add(sum, field.get(value));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    private static void number(CRC32 sum, long value) {
        for (int i = 0; i < 8; i++) sum.update((int) (value >>> i * 8) & 255);
    }
}
