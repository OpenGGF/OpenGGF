package com.openggf.tools;

import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.SpecialStageInputMapper;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2SpecialStageProvider;
import com.openggf.game.sonic2.specialstage.Sonic2SpecialStageIntro;
import com.openggf.trace.SpecialStageRunObjectsPassBinder;
import com.openggf.trace.SpecialStageRunObjectsPassBinder.CompletedPass;
import com.openggf.trace.SpecialStageTraceData;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.runs.SpecialStageRecordedPassPacing;

import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Plays a recorded Sonic 2 special stage at the console's own pace: one row per video frame,
 * and updates only on the rows where the console finished one. Only the controller input and the
 * pacing come from the recording.
 */
final class SpecialStageRecording {
    private final SpecialStageTraceData trace;
    private final Bk2Movie movie;
    private final Sonic2SpecialStageProvider provider;
    private final SpecialStageRunObjectsPassBinder passes;
    private final int entryRow, pacedRow;
    private int next;

    /** @param directory a folder with {@code metadata.json}; its BK2 lies beside it or one folder up */
    SpecialStageRecording(Path directory, Sonic2SpecialStageProvider provider) throws IOException {
        this.provider = provider;
        trace = load(directory);
        String name = trace.metadata().sourceBk2();
        Path bk2 = directory.resolve(name);
        if (!Files.exists(bk2)) bk2 = directory.toAbsolutePath().getParent().resolve(name);
        movie = new Bk2MovieLoader().load(bk2);
        int finish = trace.stageFinishedObservedFrame().orElse(-1);
        passes = new SpecialStageRunObjectsPassBinder(trace.runObjectsEndSnapshots(), trace.frameCount(),
                row -> !trace.getFrame(row).lag() || row == finish, trace.metadata().bk2FrameOffset(), movie.getFrames());
        int firstLag = 0;
        while (!trace.getFrame(firstLag).lag()) firstLag++;
        entryRow = firstLag - Sonic2SpecialStageIntro.PRE_ROLL_FRAMES;
        pacedRow = trace.runObjectsEndSnapshots().stream()
                .filter(pass -> Long.decode(String.valueOf(pass.fields().get("started_at_input_sample"))) != 0)
                .mapToInt(pass -> pass.frame()).min().orElseThrow();
        provider.initializeStage(trace.metadata().specialStageIndex(), SpecialStageStartupPolicy.TRACE_ACCURATE);
        provider.setLagCompensation(0);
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
        var metadata = load(directory).metadata();
        return List.of(metadata.mainCharacter() == null ? "sonic" : metadata.mainCharacter(),
                String.join(",", metadata.recordedSidekicks()));
    }

    int rows() {
        return trace.frameCount();
    }

    /** The row whose update ends the stage. */
    int finishRow() {
        return trace.stageFinishedObservedFrame().orElse(rows() - 1);
    }

    /** Play the next row. Returns how many updates the stage ran. */
    int step() {
        int row = next++;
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
    }

    private void update(int row) {
        int at = trace.metadata().bk2FrameOffset() + row;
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

    /** A checksum of everything a rewind would restore, except the diagnostics' wall clock. */
    long state() {
        CRC32 sum = new CRC32();
        add(sum, provider.rewindAdapter().orElseThrow().capture());
        return sum.getValue();
    }

    private static void add(CRC32 sum, Object value) {
        switch (value) {
            case null -> sum.update(0);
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

    private static void fields(CRC32 sum, Object value) {
        if (!value.getClass().getName().startsWith("com.openggf.")) {
            throw new IllegalStateException("Cannot checksum " + value.getClass());
        }
        for (Class<?> type = value.getClass(); type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getName().startsWith("diagnosticWall")) continue;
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
