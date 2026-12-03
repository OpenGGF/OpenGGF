package com.openggf.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.trace.timing.HardwareTimingStreamLoader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Sonic CD {@code ending_return} manifest kind and its three ordered disc edges
 * (hardware-timing contract, "Sonic CD natural ending and returning title"). Synthetic runs: the real
 * witness's replay controls live with its fixture.
 */
class TestCdEndingReturnContract {
    private static final String EDGE = """
            {"event":"hardware_work_completed","raw_frame":%d,"boundary":"%s","kind":"disc_work","ordinal":%d,"submission_fingerprint":"sha256:%s"}
            """;
    private static final String LEVEL = """
            {"dir":"%s","kind":"level","trace_profile":"scd_stage","bk2_frame_offset":%d,"trace_frame_count":%d,
             "zone_id":6,"act":%d,"stage_file":"%s"}""";
    private static final String TITLE = """
            {"dir":"%s","kind":"title_screen","trace_profile":"scd_title","bk2_frame_offset":%d,"trace_frame_count":%d}""";
    private static final String TRANSITION = """
            {"from_segment":%d,"to_segment":%d,"entry_kind":"%s","mode_change_bk2_frame":%d%s}""";

    @TempDir
    Path temporaryDirectory;

    private static String edge(int row, String boundary, int ordinal) {
        return EDGE.formatted(row, boundary, ordinal, Integer.toString(ordinal).repeat(64));
    }

    /** R82A then R83D, then the returning title; disc work for R83D's load and the three ending edges. */
    private Path run(String name, String segments, String transitions) throws IOException {
        Path root = Files.createDirectory(temporaryDirectory.resolve(name));
        Files.writeString(root.resolve("run_manifest.json"), """
                {"trace_schema":5,"game":"scd","run_id":"%s","source_bk2":"synthetic.bk2",
                 "segments":[%s],"transitions":[%s],"dynamic_art_gap_transitions":[]}
                """.formatted(name, segments, transitions));
        for (String member : new String[] {"000-R82A", "001-R83D", "002-title", "002-R83D"}) {
            Path directory = Files.createDirectories(root.resolve(member));
            Files.writeString(directory.resolve("metadata.json"), "{}");
        }
        return root;
    }

    private Path endingRun(String name) throws IOException {
        return run(name,
                String.join(",", LEVEL.formatted("000-R82A", 10, 20, 2, "R82A"),
                        LEVEL.formatted("001-R83D", 40, 30, 3, "R83D"), TITLE.formatted("002-title", 200, 5)),
                String.join(",", TRANSITION.formatted(0, 1, "level_advance", 30, ""),
                        TRANSITION.formatted(1, 2, "ending_return", 70, "")));
    }

    /** R83D's RunMMD at its first routine-$08 service, with its fresh load's routine-zero count. */
    private static final String STAGE = edge(40, "disc_program_entry", 0) + """
            {"event":"stage_load_interrupt_count","raw_frame":40,"ordinal":0,"load_fingerprint":"sha256:%s","routine_zero_count":0}
            """.formatted("0".repeat(64));
    private static final String ENDING = edge(90, "disc_program_entry", 1);
    private static final String BANK = edge(120, "disc_data_ready", 2);
    private static final String RETURNING = edge(200, "disc_program_entry", 3);

    private static TraceRunManifest validated(Path root) throws IOException {
        var manifest = TraceRunManifest.load(root.resolve("run_manifest.json"));
        manifest.validate(root);
        return manifest;
    }

    @Test
    void acceptsTheThreeOrderedEndingEdgesBeforeTheReturningTitle() throws IOException {
        Path root = endingRun("ending");
        var manifest = validated(root);
        assertTrue(manifest.isCdEndingReturn());
        assertFalse(manifest.isCdOpeningReturn());
        Files.writeString(root.resolve("hardware_timing.jsonl"), STAGE + ENDING + BANK + RETURNING);
        assertEquals(4, HardwareTimingStreamLoader.loadDiscWork(root, manifest).readiness().edges().size());
    }

    @Test
    void rejectsMissingMovedOrReorderedEndingEdges() throws IOException {
        Path root = endingRun("ending-edges");
        var manifest = validated(root);
        Path timing = root.resolve("hardware_timing.jsonl");
        String diagnostic = "ending run requires ENDING.MMD, its first stream bank and returning TITLEM services in order";
        // Deleting the StreamStart edge fails the run.
        assertRejected(manifest, timing, STAGE + ENDING + RETURNING.replace("ordinal\":3", "ordinal\":2"), diagnostic);
        // The title edge is the destination's first comparable row; one row either way fails.
        assertRejected(manifest, timing, STAGE + ENDING + BANK + edge(199, "disc_program_entry", 3), diagnostic);
        assertRejected(manifest, timing, STAGE + ENDING + BANK + edge(201, "disc_program_entry", 3), diagnostic);
        // ENDING.MMD at a data boundary, or the stream at a program boundary.
        assertRejected(manifest, timing, STAGE + edge(90, "disc_data_ready", 1) + BANK + RETURNING, diagnostic);
        assertRejected(manifest, timing, STAGE + ENDING + edge(120, "disc_program_entry", 2) + RETURNING, diagnostic);
        // An edge before the source member's end, or an extra one inside the window.
        assertRejected(manifest, timing, STAGE + edge(69, "disc_program_entry", 1) + BANK + RETURNING, diagnostic);
        assertRejected(manifest, timing, STAGE + ENDING + BANK + edge(150, "disc_data_ready", 3)
                + RETURNING.replace("ordinal\":3", "ordinal\":4"), diagnostic);
    }

    @Test
    void rejectsEndingReturnOutsideMetallicMadnessActThree() {
        var failure = assertThrows(IllegalStateException.class, () -> validated(run("from-act-two",
                String.join(",", LEVEL.formatted("000-R82A", 10, 20, 2, "R82A"), TITLE.formatted("002-title", 200, 5)),
                TRANSITION.formatted(0, 1, "ending_return", 30, ""))));
        assertEquals("Invalid Sonic CD transition at segment 0", failure.getMessage());
    }

    @Test
    void rejectsEndingReturnThatIsNotTheFinalTransitionToATitle() {
        var notLast = assertThrows(IllegalStateException.class, () -> validated(run("not-last",
                String.join(",", LEVEL.formatted("000-R82A", 10, 20, 2, "R82A"),
                        LEVEL.formatted("001-R83D", 40, 30, 3, "R83D"), LEVEL.formatted("002-R83D", 200, 5, 3, "R83D")),
                String.join(",", TRANSITION.formatted(0, 1, "ending_return", 30, ""),
                        TRANSITION.formatted(1, 2, "level_advance", 70, "")))));
        assertEquals("Sonic CD ending_return must be the run's only return and final transition", notLast.getMessage());
        var toLevel = assertThrows(IllegalStateException.class, () -> validated(run("to-level",
                String.join(",", LEVEL.formatted("001-R83D", 40, 30, 3, "R83D"), LEVEL.formatted("002-R83D", 200, 5, 3, "R83D")),
                TRANSITION.formatted(0, 1, "ending_return", 70, ""))));
        assertEquals("Invalid Sonic CD program endpoints", toLevel.getMessage());
    }

    @Test
    void rejectsARunWithBothReturnKinds() {
        var failure = assertThrows(IllegalStateException.class, () -> validated(run("both-returns",
                String.join(",", TITLE.formatted("000-R82A", 0, 5), TITLE.formatted("001-R83D", 10, 5),
                        TITLE.formatted("002-title", 200, 5)),
                String.join(",", TRANSITION.formatted(0, 1, "opening_return", 5, ""),
                        TRANSITION.formatted(1, 2, "ending_return", 15, "")))));
        assertEquals("Sonic CD ending_return must be the run's only return and final transition", failure.getMessage());
    }

    @Test
    void rejectsEndingOrTransitionFields() {
        var failure = assertThrows(IllegalStateException.class, () -> validated(run("transition-fields",
                String.join(",", LEVEL.formatted("001-R83D", 40, 30, 3, "R83D"), TITLE.formatted("002-title", 200, 5)),
                TRANSITION.formatted(0, 1, "ending_return", 70, ",\"rings_before\":0"))));
        assertEquals("Invalid Sonic CD transition at segment 0", failure.getMessage());
    }

    @Test
    void aRunThatEndsAtActThreeWithoutEndingReturnStaysValid() throws IOException {
        Path root = run("act-three-end",
                String.join(",", LEVEL.formatted("000-R82A", 10, 20, 2, "R82A"), LEVEL.formatted("001-R83D", 40, 30, 3, "R83D")),
                TRANSITION.formatted(0, 1, "level_advance", 30, ""));
        var manifest = validated(root);
        assertFalse(manifest.isCdEndingReturn());
        Files.writeString(root.resolve("hardware_timing.jsonl"), STAGE);
        assertEquals(1, HardwareTimingStreamLoader.loadDiscWork(root, manifest).readiness().edges().size());
    }

    private static void assertRejected(TraceRunManifest manifest, Path path, String stream, String diagnostic)
            throws IOException {
        Files.writeString(path, stream);
        var failure = assertThrows(IOException.class,
                () -> HardwareTimingStreamLoader.loadDiscWork(path.getParent(), manifest));
        assertTrue(failure.getMessage().contains(diagnostic), failure::getMessage);
    }
}
