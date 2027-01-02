package com.openggf.game.soniccd;

import com.openggf.game.GameId;
import com.openggf.i18n.UiMessages;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.trace.AbstractTraceReplayTest;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.replay.CdStageReplaySession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Installed disc stages and the optional Quartz Quadrant Act 2 Past controls. */
class TestSonicCdStageTraceReplay extends AbstractTraceReplayTest {
    private static final CdStagePayload PAYLOAD = CdStagePayload.R52B;
    private static final String FIXTURE = "rehost-fixtures/R52B/";

    @TempDir Path tempDir;
    private Path changedTrace;
    private Path publishedReport;

    @ParameterizedTest
    @EnumSource(value = CdStagePayload.class, names = {"R11A", "R51A"})
    void canonicalStage(CdStagePayload stage) throws Exception {
        Path directory = Path.of("src/test/resources/traces/scd").resolve(stage.name());
        Path installed = TraceFixtureRoot.resolve(directory);
        for (String file : new String[]{"metadata.json", "movie.bk2", "physics.csv.gz",
                "aux_state.jsonl.gz", "vint_service_timing.jsonl.gz"}) {
            assertTrue(Files.isRegularFile(installed.resolve(file)), () -> "Missing " + installed.resolve(file));
        }
        new AbstractTraceReplayTest() {
            @Override protected GameId hostedGame() { return GameId.SCD; }
            @Override protected int zone() { return SonicCdZoneRegistry.zoneIndex(stage); }
            @Override protected int act() { return SonicCdZoneRegistry.actIndex(stage); }
            @Override protected Path traceDirectory() { return directory; }
        }.replayMatchesTrace();
    }

    @Override
    protected Path reportOutputDir() {
        // These controls use local media, including a deliberate X mismatch.
        // Only the installed stages above publish into the fleet.
        return tempDir.resolve("control-reports");
    }

    @Override
    protected void onReportPublished(TestSessionOutputPaths.ReportAllocation allocation) {
        publishedReport = allocation.physicalPath();
    }

    @Override protected GameId hostedGame() { return GameId.SCD; }
    @Override protected int zone() { return SonicCdZoneRegistry.zoneIndex(PAYLOAD); }
    @Override protected int act() { return SonicCdZoneRegistry.actIndex(PAYLOAD); }

    @Override
    protected Path traceDirectory() {
        // The native data is optional and lives outside the repository.
        return changedTrace == null ? CdTestMedia.nativeFile(FIXTURE + "trace/metadata.json").getParent()
                : changedTrace;
    }

    @Override
    protected Path findBk2File(Path dir) {
        return CdTestMedia.nativeFile(FIXTURE + "movie.bk2");
    }

    @Test
    void oneExtraRingOnTheCompletedSampleFailsAtThePhysicalRow() throws Exception {
        Path source = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/scd/R11A"));
        Path changed = Files.createDirectory(tempDir.resolve("ring-control"));
        for (String file : new String[]{"metadata.json", "movie.bk2", "aux_state.jsonl.gz",
                "vint_service_timing.jsonl.gz"}) {
            Files.copy(source.resolve(file), changed.resolve(file));
        }
        try (var reader = TraceFiles.openReader(source.resolve("physics.csv.gz"))) {
            var rows = new java.util.ArrayList<>(reader.lines().toList());
            String[] first = rows.get(1).split(",", -1);
            String[] completed = rows.get(2).split(",", -1);
            assertEquals(first[5], completed[5]);
            assertNotEquals(completed[5], rows.get(3).split(",", -1)[5]);
            completed[4] = "%04X".formatted(Integer.parseInt(completed[4], 16) + 1);
            rows.set(2, String.join(",", completed));
            Files.write(changed.resolve("physics.csv"), rows);
        }
        var replay = new AbstractTraceReplayTest() {
            @Override protected GameId hostedGame() { return GameId.SCD; }
            @Override protected int zone() { return SonicCdZoneRegistry.zoneIndex(CdStagePayload.R11A); }
            @Override protected int act() { return SonicCdZoneRegistry.actIndex(CdStagePayload.R11A); }
            @Override protected Path traceDirectory() { return changed; }
            @Override protected Path reportOutputDir() { return tempDir.resolve("ring-reports"); }
        };
        AssertionError failure = assertThrows(AssertionError.class, replay::replayMatchesTrace);
        assertTrue(failure.getMessage().contains("First error: frame 0 -- rings mismatch"), failure::getMessage);
        assertTrue(failure.getMessage().contains("Totals: 1 error,"), failure::getMessage);
    }

    @Test
    void changedCompletedSampleFailsJUnitAndPublishesPhysicalRow() throws Exception {
        Path source = traceDirectory();
        changedTrace = Files.createDirectory(tempDir.resolve("changed"));
        Files.copy(source.resolve("metadata.json"), changedTrace.resolve("metadata.json"));
        Files.copy(source.resolve("aux_state.jsonl"), changedTrace.resolve("aux_state.jsonl"));
        var rows = Files.readAllLines(source.resolve("physics.csv"));
        // The initial iteration is sampled twice. Change X only on the
        // completed sample (row 1) and expect the comparison on physical row 0.
        var first = rows.get(1).split(",", -1);
        var completed = rows.get(2).split(",", -1);
        assertEquals(first[5], completed[5], "The load's iteration spans a counter plateau");
        completed[9] = "%04X".formatted((Integer.parseInt(completed[9], 16) + 64) & 0xffff);
        rows.set(2, String.join(",", completed));
        Files.write(changedTrace.resolve("physics.csv"), rows);
        AssertionError failure = assertThrows(AssertionError.class, super::replayMatchesTrace);
        assertTrue(failure.getMessage().contains("First error: frame 0 -- x mismatch"), failure::getMessage);
        assertTrue(failure.getMessage().contains("Totals: 1 error,"), failure::getMessage);
        assertNotNull(publishedReport);
        String contextName = publishedReport.getFileName().toString().replaceFirst("(_report)?\\.json$", "_context.txt");
        String context = Files.readString(publishedReport.resolveSibling(contextName));
        assertTrue(context.contains("raw_row=0 expected_row=1"), context);
    }

    @Test
    void rejectsWrongMovieAndDiscBeforePreparingAnyRow() throws Exception {
        var trace = TraceData.load(traceDirectory());
        var host = new SonicCdGameModule();
        var wrongMovie = CdTestMedia.nativeFile("rehost-fixtures/R52A/movie.bk2");
        IOException wrongMovieFailure = assertThrows(IOException.class,
                () -> CdStageReplaySession.prepare(trace, wrongMovie, host));
        assertTrue(wrongMovieFailure.getMessage().contains("source_bk2_sha256"));

        var session = CdStageReplaySession.prepare(trace, findBk2File(traceDirectory()), host);
        for (var release : List.of(CdReleaseVariant.JAPAN, CdReleaseVariant.EUROPE)) {
            try (var wrongDisc = CdDiscDataSource.open(CdTestMedia.disc(release))) {
                IOException wrongDiscFailure = assertThrows(IOException.class,
                        () -> session.prepareStageLoad(host, wrongDisc));
                assertEquals(UiMessages.text("menu.soniccd.disc.replay_other_release",
                        Map.of("release", release.name())), wrongDiscFailure.getMessage());
                assertEquals(0, session.nextIndex());
            }
        }
    }
}
