package com.openggf.trace.timing;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.tests.trace.TraceV5TestFixture;
import com.openggf.trace.TraceData;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.trace.replay.CdStageReplaySession.Admission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class TestCdStageReplaySession {
    @TempDir Path directory;
    private Path movie;

    @BeforeEach
    void writeStage() throws Exception {
        Files.writeString(directory.resolve("metadata.json"), """
                {"game":"scd","trace_profile":"scd_stage","trace_schema":5,"zone":"qqz","zone_id":3,
                 "stage_file":"R52B","act":2,"time_zone":"past","time_zone_id":0,"good_future":0,
                 "characters":["sonic"],"bk2_frame_offset":1,"trace_frame_count":4}
                """);
        StringBuilder rows = new StringBuilder(TraceV5TestFixture.LEVEL_HEADER).append('\n');
        int[] vints = {41, 42, 42, 43};
        for (int row = 0; row < vints.length; row++) {
            String[] values = TraceV5TestFixture.levelRow(row).split(",");
            values[5] = row == 3 ? "0002" : "0001";
            values[6] = "%04X".formatted(vints[row]);
            rows.append(String.join(",", values)).append('\n');
        }
        Files.writeString(directory.resolve("physics.csv"), rows);

        movie = directory.resolve("input.bk2");
        String log = "[Input]\nLogKey:#Power|Reset|#P1 Up|P1 Down|P1 Left|P1 Right|P1 A|P1 B|P1 C|P1 Start|\n"
                + "|..|........|\n".repeat(5) + "[/Input]\n";
        try (var zip = new ZipOutputStream(Files.newOutputStream(movie))) {
            zip.putNextEntry(new ZipEntry("Input Log.txt"));
            zip.write(log.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    @Test
    void rowZeroAndLostVIntConsumeInputWithoutDrivingGameplay() throws Exception {
        writeTiming(2);
        var session = prepare();
        assertTrue(session.timingObserved());
        assertEquals(CdStagePayload.R52B, session.payload());
        assertEquals(40, CdStageReplaySession.stageEntryBase(session.trace()));

        var zero = session.prepareNextRow();
        assertEquals(Admission.LOADED_ROW_ZERO, zero.admission());
        assertEquals(1, zero.input().frameIndex());
        assertEquals(2, zero.comparisonIndex());
        assertSame(zero, session.prepareNextRow());
        assertSame(zero, session.step(() -> fail("row zero main loop"), () -> fail("row zero V-INT"), () -> 0));
        assertEquals(Admission.VBLANK_ONLY,
                session.step(() -> fail("plateau main loop"), () -> 0, () -> fail("serviced plateau")).admission());
        var lost = session.step(() -> fail("lost-V-INT main loop"), () -> fail("lost V-INT"), () -> 0);
        assertEquals(Admission.UNSERVICED_VBLANK, lost.admission());

        session.rewindAfterRestore(2);
        assertEquals(lost, session.prepareNextRow(), "rewind restores the timing admission and physical input");
        session.commitRow(session.prepareNextRow(), 0);
        var attempts = new AtomicInteger();
        var full = session.prepareNextRow();
        assertEquals(Admission.MAIN_LOOP, full.admission());
        assertSame(full, session.step(() -> {
            assertSame(full, session.prepareNextRow(), "setup retry keeps the same physical row");
            attempts.incrementAndGet();
            return 0;
        }, () -> attempts.get() == 1, () -> fail("main loop skip"), () -> fail("main loop consume only")));
        assertEquals(2, attempts.get());
        assertTrue(session.isComplete());
    }

    @Test
    void rejectsInvalidTimingDuringPreparationAndPreservesObservedEmpty() throws Exception {
        assertFalse(prepare().timingObserved());
        Files.writeString(directory.resolve("vint_service_timing.jsonl"), "");
        assertTrue(prepare().timingObserved());

        writeTiming(0);
        var invalid = assertThrows(IllegalStateException.class, this::prepare);
        assertTrue(invalid.getMessage().contains("vint_not_serviced on raw_frame 0"));
        writeTiming(3);
        invalid = assertThrows(IllegalStateException.class, this::prepare);
        assertTrue(invalid.getMessage().contains("vint_not_serviced on raw_frame 3"));
    }

    @Test
    void stageProgramRejectsConflictingActOrPeriod() throws Exception {
        Path metadata = directory.resolve("metadata.json");
        String original = Files.readString(metadata);
        var media = new CdHostedMedia();
        assertEquals(media.levelNamed("R52B", 1), media.levelOfTrace(directory));
        Files.writeString(metadata, original.replace("\"act\":2", "\"act\":1"));
        var error = assertThrows(IOException.class, () -> media.levelOfTrace(directory));
        assertTrue(error.getMessage().startsWith("act="));
        Files.writeString(metadata, original.replace("\"time_zone_id\":0", "\"time_zone_id\":1"));
        error = assertThrows(IOException.class, () -> media.levelOfTrace(directory));
        assertTrue(error.getMessage().startsWith("time_zone_id="));
    }

    private CdStageReplaySession prepare() throws IOException {
        return CdStageReplaySession.prepare(TraceData.load(directory), movie, new SonicCdGameModule());
    }

    private void writeTiming(int row) throws IOException {
        Files.writeString(directory.resolve("vint_service_timing.jsonl"),
                "{\"event\":\"vint_not_serviced\",\"raw_frame\":" + row + "}\n");
    }
}
