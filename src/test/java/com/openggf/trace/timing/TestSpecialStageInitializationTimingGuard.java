package com.openggf.trace.timing;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Decision;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.PreparedPhase;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestSpecialStageInitializationTimingGuard {
    @TempDir Path directory;

    private static final TraceRunManifest MANIFEST = new TraceRunManifest(
            "s3k", "run", "movie.bk2", "checksum", List.of(), List.of());
    private static final NativeLevelLoadInputs INPUTS = NativeLevelLoadInputs.fromRom(
            new RomByteReader(new byte[] {1, 2, 3}), List.of(), List.of(0));
    private static final PreparedPhase SETUP = new PreparedPhase(1, 1, Phase.SPECIAL_STAGE_SETUP, INPUTS);
    private static final PreparedPhase TAIL = new PreparedPhase(1, 2, Phase.SPECIAL_STAGE_ENTRY_TAIL, INPUTS);

    @Test
    void committedNativeStreamCoversEveryDeclaredSpecialStageVisit() throws Exception {
        Path run = Path.of("src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds");
        var manifest = TraceRunManifest.load(run.resolve("run_manifest.json"));
        Path companion = run.resolve("special_stage_initialization_timing.jsonl.gz");
        assertEquals("5581013866a96572ad1a3431ccc7cd0bde283f5b86716ab9d41e6d58303d59dc",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(Files.readAllBytes(companion))));

        var stages = manifest.segments().stream().filter(segment -> "special_stage".equals(segment.kind())).toList();
        var last = manifest.segments().getLast();
        var events = InitializationTimingStreamLoader.loadSpecialStageRun(run, manifest,
                Math.addExact(last.bk2FrameOffset(), last.traceFrameCount())).events();
        var starts = events.stream().filter(event -> event.phaseOrdinal() == 1
                && event.operation() == InitializationTimingEvent.Operation.RESUME).toList();
        assertEquals(stages.size(), starts.size());
        for (int index = 0; index < stages.size(); index++) {
            var setup = starts.get(index);
            var stage = stages.get(index);
            assertEquals(index + 1L, setup.loadOrdinal());
            assertTrue(setup.rawFrame() >= stage.bk2FrameOffset()
                    && setup.rawFrame() + 1L < (long) stage.bk2FrameOffset() + stage.traceFrameCount(),
                    "startup must close inside " + stage.dir());
        }
    }

    @Test
    void requiresBothPreparedPhasesInOrderWithTheirOwnFingerprint() throws IOException {
        var port = new InitializationTimingReplayPort(load(validStream()));
        port.beginRawFrame(8);
        assertThrows(IllegalStateException.class, () -> port.next(TAIL));
        assertEquals(Decision.HOLD, port.next(SETUP));
        assertThrows(IllegalStateException.class, () -> port.beginRawFrame(10));
        port.beginRawFrame(9);
        assertEquals(Decision.RESUME, port.next(SETUP));
        assertThrows(IllegalStateException.class, () -> port.next(TAIL));
        port.beginRawFrame(10);
        var wrongInputs = NativeLevelLoadInputs.fromRom(
                new RomByteReader(new byte[] {3, 2, 1}), List.of(), List.of(0));
        assertThrows(IllegalStateException.class,
                () -> port.next(new PreparedPhase(1, 2, Phase.SPECIAL_STAGE_ENTRY_TAIL, wrongInputs)));
        assertEquals(Decision.VINT_0, port.next(TAIL));
        assertThrows(IllegalStateException.class, port::verifyRunComplete);
        assertEquals(Decision.RESUME, port.next(TAIL));
        port.verifyRunComplete();
    }

    @Test
    void rejectsMaskServicesAndAnIncompleteOrDisconnectedTail() {
        assertThrows(IOException.class, () -> load(validStream().replace(
                event(8, 0, SETUP, "hold"), event(8, 0, SETUP, "vint_0") + event(8, 1, SETUP, "hold"))));
        assertThrows(IOException.class, () -> load(event(9, 0, SETUP, "resume")));
        assertThrows(IOException.class, () -> load(validStream().replace("\"raw_frame\":10", "\"raw_frame\":11")));
        assertThrows(IOException.class, () -> load(validStream().replace(
                event(10, 1, TAIL, "resume"), event(10, 1, TAIL, "vint_0") + event(10, 2, TAIL, "resume"))));
    }

    @Test
    void refusesClockAndGameplayFieldsAndKeepsTheLevelNamespaceIndependent() throws IOException {
        assertThrows(IOException.class, () -> load(validStream().replace(
                "\"operation\":\"hold\"", "\"operation\":\"hold\",\"v_int_run_count\":12")));
        assertThrows(IOException.class, () -> load(validStream().replace(
                "\"operation\":\"hold\"", "\"operation\":\"hold\",\"rng_seed\":12")));
        load(validStream());
        assertFalse(InitializationTimingStreamLoader.loadRun(directory, MANIFEST, 20).hasRecordedInput());
        Files.writeString(directory.resolve("initialization_timing.jsonl"), validStream());
        assertThrows(IOException.class, () -> InitializationTimingStreamLoader.loadRun(directory, MANIFEST, 20));
    }

    private InitializationTimingSchedule load(String content) throws IOException {
        Files.writeString(directory.resolve("special_stage_initialization_timing.jsonl"), content);
        return InitializationTimingStreamLoader.loadSpecialStageRun(directory, MANIFEST, 20);
    }

    private static String validStream() {
        return event(8, 0, SETUP, "hold") + event(9, 0, SETUP, "resume")
                + event(10, 0, TAIL, "vint_0") + event(10, 1, TAIL, "resume");
    }

    private static String event(int row, int sequence, PreparedPhase phase, String operation) {
        return ("{\"event\":\"load_phase_timing\",\"raw_frame\":%d,\"sequence\":%d,"
                + "\"load_ordinal\":%d,\"phase_ordinal\":%d,\"phase\":\"%s\","
                + "\"submission_fingerprint\":\"%s\",\"operation\":\"%s\"}\n")
                .formatted(row, sequence, phase.loadOrdinal(), phase.phaseOrdinal(),
                        phase.phase().wireName(), phase.fingerprint(), operation);
    }
}
