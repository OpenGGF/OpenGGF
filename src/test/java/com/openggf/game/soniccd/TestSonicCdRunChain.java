package com.openggf.game.soniccd;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.LevelFrameResult;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.media.CdTestDisc;
import com.openggf.game.soniccd.objects.common.CdFlower;
import com.openggf.game.soniccd.objects.common.CdRing;
import com.openggf.game.soniccd.objects.ppz.PpzPlatform;
import com.openggf.game.soniccd.objects.qqz.ObjNoroNoro;
import com.openggf.game.soniccd.objects.qqz.ObjNoroSpikes;
import com.openggf.game.soniccd.objects.qqz.ObjSasori;
import com.openggf.game.soniccd.objects.qqz.ObjSasoriGun;
import com.openggf.game.soniccd.objects.qqz.ObjSasoriMissile;
import com.openggf.game.soniccd.objects.shared.ObjHDoorSplash;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.special.CdSpecialStageProvider;
import com.openggf.game.soniccd.special.CdSpecialStageResults;
import com.openggf.game.soniccd.special.CdSpecialStageSession;
import com.openggf.game.soniccd.title.CdTitleScreen;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.tests.SessionInvocationExtension;
import com.openggf.tests.trace.TraceFleetCoverage;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.tools.RecordingFrameDriver;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.CdStageReplaySession.Admission;
import com.openggf.trace.replay.CdStageTraceComparison;
import com.openggf.trace.replay.runs.CdRunReplaySession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.opentest4j.AssertionFailedError;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cold launch at the first campaign stage, then one movie and production
 * lifecycle through every edge. Assert exact physical destination entry and
 * compare the source and destination through the final movie row.
 */
@ExtendWith(SessionInvocationExtension.class)
class TestSonicCdRunChain {
    @RegisterExtension
    static final CdTestDisc DISC = new CdTestDisc();

    @TempDir
    Path temporaryDirectory;

    @ParameterizedTest
    @ValueSource(strings = {"act-clear", "present-to-past", "present-to-future"})
    void campaignMovieCrossesItsNativeBoundary(String name) throws Exception {
        Path discPath = CdTestMedia.usaCue();
        Path run = runRoot().resolve(name);
        var palms = new CdStageObjectCheck(CdStagePayload.R11A);
        replayCampaign(run, discPath, null, () -> palms.requireSeen(CdRing.class), palms);
        if (name.equals("act-clear")) {
            replayCampaign(run, discPath, "PROFILED");
            rejectsAlteredStageLoadCount(run, discPath);
        }
    }

    @Test
    void bossMovieAdvancesToNextRound() throws Exception {
        var palms = new CdStageObjectCheck(CdStagePayload.R12A);
        replayCampaign(runRoot().resolve("boss-to-next-round"), CdTestMedia.usaCue(), null,
                () -> palms.requireSeen(ObjHDoorSplash.class, PpzPlatform.class), palms);
    }

    @Test
    void bossMovieRejectsEarlyNextRoundReadiness() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("boss-to-next-round-early");
        copyRun(runRoot().resolve("boss-to-next-round"), altered);
        Path payload = altered.resolve("hardware_timing.jsonl.gz");
        List<String> rows;
        try (var reader = TraceFiles.openReader(payload)) {
            rows = new ArrayList<>(reader.lines().toList());
        }
        var mapper = new ObjectMapper();
        int choice = rows.size() - 2;
        var event = (ObjectNode) mapper.readTree(rows.get(choice));
        assertEquals(2, event.path("ordinal").asInt());
        assertEquals(15059, event.path("raw_frame").asInt());
        event.put("raw_frame", 15058);
        rows.set(choice, event.toString());
        try (var output = new GZIPOutputStream(Files.newOutputStream(payload))) {
            output.write((String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8));
        }

        var failure = assertThrows(IOException.class, () -> replayCampaign(altered, disc));
        assertEquals("Disc work does not match the verified program and service at ordinal 2", failure.getMessage());
    }

    @Test
    void candidateCampaignMovieIncludesSpecialStage() throws Exception {
        Path disc = CdTestMedia.usaCue();
        String directory = System.getProperty("soniccd.special.run.directory");
        if (directory != null) {
            replayCampaign(Path.of(directory), disc);
            return;
        }
        for (String name : List.of("special-failed", "special-won-full")) {
            replayCampaign(runRoot().resolve(name), disc);
        }
    }

    @Test
    void alteredCandidateReportsSpecialStageObservation() throws IOException {
        Path disc = CdTestMedia.usaCue();
        String directory = System.getProperty("soniccd.special.run.altered.directory");
        Path altered = directory == null
                ? copyWithAlteredSpecialObservation(runRoot().resolve("special-failed"))
                : Path.of(directory);
        var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("Sonic CD special program mismatch")
                && failure.getMessage().contains("SPECIAL_STAGE at BK2 row")
                && failure.getMessage().contains(" x expected "), failure::getMessage);
        System.out.println("Negative Sonic CD special observation: " + failure.getMessage());
    }

    @Test
    void candidateMovieStartsAtTitleAndEntersNewGame() throws Exception {
        replayCampaign(titleCandidate(), CdTestMedia.usaCue());
    }

    @Test
    void openingMovieReturnsNaturallyToTitle() throws Exception {
        replayOpening(runRoot().resolve("opening-return"), CdTestMedia.usaCue());
    }

    @Test
    void openingMovieDetectsAlteredReturningTitleCounter() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("opening-return-altered");
        copyRun(runRoot().resolve("opening-return"), altered);
        Path payload = altered.resolve("001-title/physics.csv.gz");
        List<String> rows;
        try (var reader = com.openggf.trace.TraceFiles.openReader(payload)) {
            rows = new java.util.ArrayList<>(reader.lines().toList());
        }
        incrementFirstTitleCounter(rows);
        try (var output = new GZIPOutputStream(Files.newOutputStream(payload))) {
            output.write((String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8));
        }
        var failure = assertThrows(AssertionFailedError.class, () -> replayOpening(altered, disc));
        assertTrue(failure.getMessage().contains("TITLEM at BK2 row 8901 vint_counter expected 2 actual 1"),
                failure::getMessage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"observation", "remove-lag", "misplace-lag"})
    void titleCandidateDetectsAlteredPhysicalEvidence(String mutation) throws Exception {
        Path source = titleCandidate();
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve(mutation);
        copyRun(source, altered);
        Path member = altered.resolve("000-title");
        Path payload = member.resolve(mutation.equals("observation") ? "physics.csv.gz" : "title_lag_timing.jsonl.gz");
        List<String> lines;
        try (var reader = com.openggf.trace.TraceFiles.openReader(payload)) {
            lines = new java.util.ArrayList<>(reader.lines().toList());
        }
        switch (mutation) {
            case "observation" -> incrementFirstTitleCounter(lines);
            case "remove-lag" -> lines.removeFirst();
            case "misplace-lag" -> lines.set(0, lines.getFirst().replaceFirst("[0-9]+", "0"));
            default -> throw new IllegalArgumentException(mutation);
        }
        try (var output = new GZIPOutputStream(Files.newOutputStream(payload))) {
            output.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        }
        if (mutation.equals("misplace-lag")) {
            var failure = assertThrows(IOException.class, () -> replayCampaign(altered, disc));
            assertTrue(failure.getMessage().contains("outside the title lag phase"), failure::getMessage);
        } else {
            var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
            assertTrue(failure.getMessage().contains("TITLEM at BK2 row"), failure::getMessage);
        }
    }

    private static void copyRun(Path source, Path altered) throws IOException {
        try (var paths = Files.walk(source)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                Path copy = altered.resolve(source.relativize(file));
                Files.createDirectories(copy.getParent());
                Files.copy(file, copy);
            }
        }
    }

    private static void incrementFirstTitleCounter(List<String> rows) {
        var cells = rows.get(1).split(",");
        cells[1] = Integer.toString(Integer.parseInt(cells[1]) + 1);
        rows.set(1, String.join(",", cells));
    }

    private static void replayOpening(Path directory, Path discPath) throws Exception {
        var manifest = TraceRunManifest.load(directory.resolve("run_manifest.json"));
        var module = new SonicCdGameModule();
        var replay = CdRunReplaySession.prepare(directory, directory.resolve(manifest.sourceBk2()), module);
        assertTrue(replay.isOpeningReturn());
        GameServices.configuration().setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        GameServices.configuration().setSessionOverride(SonicConfiguration.LOAD_TIME_SIMULATION, "PROFILED");
        var disc = DISC.borrow(discPath);
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.useOriginalRecordingForNextBoot();
            boot.setBootToTitle(true);
            var loop = boot.boot(disc, module, 0, 0);
            var screen = (CdTitleScreen) GameServices.module().getTitleScreenProvider();
            replay.installDiscWork(com.openggf.game.session.SessionManager.getCurrentGameplayMode());
            try (var ignored = RecordedInputOwnership.acquire(loop.getInputHandler())) {
                var movie = replay.movie();
                BitSet compared = new BitSet();
                while (!replay.isComplete()) {
                    int row = replay.movieRow();
                    var previous = row == 0 ? null : movie.getFrame(row - 1);
                    Runnable step = () -> stepProgram(loop, movie.getFrame(row), previous);
                    boolean transition = replay.segmentComplete();
                    String mismatch = transition
                            ? replay.stepTitleTransitionRow(screen, step)
                            : replay.stepTitleRow(screen, step);
                    assertNull(mismatch, "Sonic CD opening return mismatch");
                    if (!transition || !replay.segmentComplete() || replay.isComplete()) compared.set(row);
                }
                replay.verifyDiscWorkComplete();
                assertEquals(movie.getFrameCount(), replay.movieRow());
                assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
                recordCompletedRun(directory, manifest, compared);
            }
        }
    }

    private static Path titleCandidate() {
        String directory = System.getProperty("soniccd.title.run.directory");
        return directory == null ? runRoot().resolve("title-new-game") : Path.of(directory);
    }

    @Test
    void attractMovieReplaysDemoAndReturnsToTitle() throws Exception {
        replayCampaign(runRoot().resolve("attract-demo"), CdTestMedia.usaCue());
    }

    @Test
    void attractMovieRejectsAlteredDemoIdentity() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = alteredAttract("demo-wrong-identity", "hardware_timing.jsonl.gz", rows -> {
            // Use an independently valid TITLEM digest in both events so that
            // the verified demo file binding, rather than their agreement, rejects it.
            var mapper = new ObjectMapper();
            var titleIdentity = mapper.readTree(rows.get(2)).path("submission_fingerprint").textValue();
            var edge = (ObjectNode) mapper.readTree(rows.get(3));
            var count = (ObjectNode) mapper.readTree(rows.get(4));
            edge.put("submission_fingerprint", titleIdentity);
            count.put("load_fingerprint", titleIdentity);
            rows.set(3, edge.toString());
            rows.set(4, count.toString());
        });
        var failure = assertThrows(IOException.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("verified attract service at ordinal 3"), failure::getMessage);
    }

    @Test
    void attractMovieRejectsMovedTitleReturn() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = alteredAttract("demo-wrong-return-row", "hardware_timing.jsonl.gz", rows ->
                alterLast(rows, "hardware_work_completed", 13258, "raw_frame", 13257));
        var failure = assertThrows(IOException.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("attract run requires demo and returning TITLEM"),
                failure::getMessage);
    }

    @Test
    void attractMovieDetectsAlteredDemoLoadCount() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = alteredAttract("demo-altered-count", "hardware_timing.jsonl.gz", rows -> {
            var returning = rows.removeLast();
            alterLast(rows, "stage_load_interrupt_count", 11012, "routine_zero_count", 25);
            rows.add(returning);
        });
        var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("R11A first completed stage clock at BK2 row 11012"),
                failure::getMessage);
    }

    @Test
    void attractMovieDetectsAlteredReturningTitleCounter() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = alteredAttract("demo-altered-title", "003-title/physics.csv.gz",
                TestSonicCdRunChain::incrementFirstTitleCounter);
        var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("TITLEM at BK2 row 13258 vint_counter expected 2 actual 1"),
                failure::getMessage);
    }

    private Path alteredAttract(String name, String payload, RowEdit edit) throws IOException {
        Path altered = temporaryDirectory.resolve(name);
        copyRun(runRoot().resolve("attract-demo"), altered);
        alterTiming(altered.resolve(payload), edit);
        return altered;
    }

    @Test
    void savedCampaignMovie() throws Exception {
        Path run = savedRun();
        var patrol = new CdStageObjectCheck(CdStagePayload.R51A);
        var quartz = new CdStageObjectCheck(CdStagePayload.R52A);
        replayCampaign(run, CdTestMedia.usaCue(), null, () -> {
            if (run.equals(runRoot().resolve("quartz-full"))) {
                patrol.requireSeen(ObjSasori.class, ObjSasoriGun.class);
                quartz.requireSeen(ObjSasori.class, ObjSasoriGun.class, ObjSasoriMissile.class,
                        ObjNoroNoro.class, ObjNoroSpikes.class, CdFlower.class);
                checkQuartzRestore();
            }
        }, patrol, quartz);
    }

    private static final Set<Class<?>> QUARTZ_ACTORS = Set.of(ObjSasori.class, ObjSasoriGun.class,
            ObjSasoriMissile.class, ObjNoroNoro.class, ObjNoroSpikes.class, CdFlower.class);

    // The saved run ends with both enemy families, a live shot and flowers from defeated enemies.
    // After checking the entire movie, compare one more turn of those actors across restore.
    private static void checkQuartzRestore() {
        var objects = GameServices.level().getObjectManager();
        objects.validateRewindReferenceClosure();
        var rewind = objects.rewindSnapshottable();
        var snapshot = rewind.capture();
        var slots = objects.occupiedDynamicSlotIdsWithReservations();
        var next = advanceQuartzActors();
        assertEquals(QUARTZ_ACTORS, next.stream().map(QuartzActor::type).collect(Collectors.toSet()));
        rewind.restore(snapshot);
        objects.validateRewindReferenceClosure();
        assertEquals(slots, objects.occupiedDynamicSlotIdsWithReservations());
        assertEquals(next, advanceQuartzActors());
    }

    private record QuartzActor(int slot, Class<?> type, int x, int y, int flowerAnimation) {}

    private static List<QuartzActor> advanceQuartzActors() {
        var objects = GameServices.level().getObjectManager();
        var actors = objects.getActiveObjects().stream()
                .filter(o -> QUARTZ_ACTORS.contains(o.getClass()))
                .map(AbstractObjectInstance.class::cast)
                .filter(o -> !o.isDestroyed())
                .sorted(Comparator.comparingInt(AbstractObjectInstance::getSlotIndex)).toList();
        for (var actor : actors) {
            int x = actor.getX();
            actor.update(objects.getVblaCounter() + 1, GameServices.sprites().getMainPlayable());
            if (actor instanceof ObjSasoriMissile shot) {
                // SasoriObject_0_RoutineC (objects/r5/sasori.asm:210-235) sets collision and speed.
                // loc_20D51A (objects/r5/sasori.asm:298-304) adds that speed every turn.
                assertEquals(0xB2, shot.getCollisionFlags());
                assertEquals(3, Math.abs(shot.getX() - x));
            } else if (actor instanceof ObjNoroSpikes spikes) {
                // NoroNoroObject_0_Routine4 (objects/r5/noro_noro.asm:56-93).
                assertEquals(0xB0, spikes.getCollisionFlags());
            } else if (actor instanceof CdFlower flower) {
                assertTrue(flower.anim() >= 0, "A planted flower must have its stage animation");
            }
        }
        return actors.stream().filter(o -> !o.isDestroyed())
                .map(o -> new QuartzActor(o.getSlotIndex(), o.getClass(), o.getX(), o.getY(),
                        o instanceof CdFlower flower ? flower.anim() : -1)).toList();
    }

    @Test
    void endingMovieReturnsNaturallyToTitle() throws Exception {
        replayCampaign(endingRun(), CdTestMedia.usaCue());
    }

    @Test
    void endingMovieRejectsTheOtherEndingsStream() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("ending-swapped-stream");
        copyRun(endingRun(), altered);
        var source = DISC.borrow(disc);
        String good = streamFingerprint(source, com.openggf.game.soniccd.CdNativeFile.GOODENDSTM);
        String bad = streamFingerprint(source, com.openggf.game.soniccd.CdNativeFile.BADENDSTM);
        // The bad ending's production submission names BADEND.STM, so the recorded GOODEND.STM completion mismatches.
        alterTiming(altered.resolve("hardware_timing.jsonl.gz"), rows -> {
            int stream = rows.size() - 2;
            var edge = (ObjectNode) new ObjectMapper().readTree(rows.get(stream));
            edge.put("submission_fingerprint", good);
            rows.set(stream, edge.toString());
        });
        var failure = assertThrows(com.openggf.game.timing.UnmatchedRecordedCompletionException.class,
                () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("expected completion: DISC_WORK#4 " + good
                + "; engine pending: DISC_WORK#4 " + bad), failure::getMessage);
    }

    @Test
    void endingMovieComparesTheReturningTitle() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("ending-altered-title");
        copyRun(endingRun(), altered);
        alterTiming(altered.resolve("003-title/physics.csv.gz"), TestSonicCdRunChain::incrementFirstTitleCounter);
        var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("TITLEM at BK2 row"), failure::getMessage);
    }

    /** The returning title edge is the destination's first comparable row; one row either way fails the run. */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void endingMovieRejectsAShiftedTitleEdge(int shift) throws Exception {
        int ordinal = 5;
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("ending-shift-" + ordinal + "-" + shift);
        copyRun(endingRun(), altered);
        alterTiming(altered.resolve("hardware_timing.jsonl.gz"), rows -> {
            for (int index = 0; index < rows.size(); index++) {
                var edge = (ObjectNode) new ObjectMapper().readTree(rows.get(index));
                if (edge.path("event").asText().equals("hardware_work_completed")
                        && edge.path("ordinal").asInt() == ordinal) {
                    edge.put("raw_frame", edge.path("raw_frame").asInt() + shift);
                    rows.set(index, edge.toString());
                }
            }
        });
        var failure = assertThrows(IOException.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("ending run requires ENDING.MMD, its first stream bank and returning "
                + "TITLEM services in order"), failure::getMessage);
    }

    private static String streamFingerprint(CdDiscDataSource source, com.openggf.game.soniccd.CdNativeFile file)
            throws IOException {
        return com.openggf.game.soniccd.CdDiscWork.resolve(source.assets().entry(file),
                com.openggf.game.timing.DiscWorkRole.STREAM_START).fingerprint();
    }

    private static Path endingRun() {
        String directory = System.getProperty("soniccd.ending.run.directory");
        return directory == null ? runRoot().resolve("metallic-ending") : Path.of(directory);
    }

    @Test
    void savedCampaignMovieRejectsAlteredStageLoadCount() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("saved-altered-count");
        copyRun(savedRun(), altered);
        alterTiming(altered.resolve("hardware_timing.jsonl.gz"), rows -> alterLast(rows,
                "stage_load_interrupt_count", 7318, "routine_zero_count", 24));
        var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("R52A first completed stage clock at BK2 row 7318"),
                failure::getMessage);
    }

    @Test
    void savedCampaignMovieRejectsMovedReadinessEdge() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("saved-moved-edge");
        copyRun(savedRun(), altered);
        alterTiming(altered.resolve("hardware_timing.jsonl.gz"), rows -> {
            var count = rows.removeLast();
            alterLast(rows, "hardware_work_completed", 7318, "raw_frame", 7317);
            rows.add(count);
        });
        var failure = assertThrows(IOException.class, () -> replayCampaign(altered, disc));
        assertEquals("Disc work does not match the verified program and service at ordinal 1", failure.getMessage());
    }

    @Test
    void savedCampaignMovieDetectsDroppedLostVInt() throws Exception {
        Path disc = CdTestMedia.usaCue();
        Path altered = temporaryDirectory.resolve("saved-dropped-vint");
        copyRun(savedRun(), altered);
        alterTiming(altered.resolve("000-R51A/vint_service_timing.jsonl.gz"), rows ->
                assertEquals("{\"event\":\"vint_not_serviced\",\"raw_frame\":1369}", rows.removeFirst()));
        var failure = assertThrows(AssertionFailedError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("R51A completed V-INT counter at BK2 row 3582"),
                failure::getMessage);
    }

    private static void alterLast(List<String> rows, String event, int rawFrame, String field, int value)
            throws IOException {
        var row = (ObjectNode) new ObjectMapper().readTree(rows.getLast());
        assertEquals(event, row.path("event").textValue());
        assertEquals(rawFrame, row.path("raw_frame").intValue());
        row.put(field, value);
        rows.set(rows.size() - 1, row.toString());
    }

    private static void alterTiming(Path payload, RowEdit edit) throws IOException {
        List<String> rows;
        try (var reader = TraceFiles.openReader(payload)) {
            rows = new ArrayList<>(reader.lines().toList());
        }
        edit.apply(rows);
        try (var output = new GZIPOutputStream(Files.newOutputStream(payload))) {
            output.write((String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    private interface RowEdit {
        void apply(List<String> rows) throws IOException;
    }

    private static Path savedRun() {
        String directory = System.getProperty("soniccd.saved.run.directory");
        return directory == null ? runRoot().resolve("quartz-full") : Path.of(directory);
    }

    private static Path runRoot() {
        String directory = System.getProperty("soniccd.run.root");
        return directory == null ? TraceFixtureRoot.resolve(Path.of("src/test/resources/traces/scd/runs"))
                : Path.of(directory);
    }

    private Path copyWithAlteredSpecialObservation(Path source) throws IOException {
        Path destination = temporaryDirectory.resolve("altered-special");
        try (var paths = Files.walk(source)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                Path relative = source.relativize(file);
                Path copy = destination.resolve(relative);
                Files.createDirectories(copy.getParent());
                if (relative.equals(Path.of("001-special", "physics.csv.gz"))) {
                    alterFirstSpecialPosition(file, copy);
                } else {
                    Files.copy(file, copy);
                }
            }
        }
        return destination;
    }

    private static void alterFirstSpecialPosition(Path source, Path destination) throws IOException {
        try (var reader = new BufferedReader(new InputStreamReader(
                     new GZIPInputStream(Files.newInputStream(source)), StandardCharsets.UTF_8));
             var writer = new BufferedWriter(new OutputStreamWriter(
                     new GZIPOutputStream(Files.newOutputStream(destination)), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            int x = List.of(header.split(",")).indexOf("x");
            assertTrue(x >= 0, "Special-stage observation has an x column");
            String[] first = reader.readLine().split(",", -1);
            first[x] = Long.toHexString(Long.parseUnsignedLong(first[x], 16) + 1);
            writer.write(header + "\n" + String.join(",", first) + "\n");
            reader.transferTo(writer);
        }
    }

    private void rejectsAlteredStageLoadCount(Path source, Path disc) throws IOException {
        Path altered = temporaryDirectory.resolve("altered-stage-load-count");
        copyRun(source, altered);
        Path payload = altered.resolve("hardware_timing.jsonl.gz");
        List<String> rows;
        try (var reader = TraceFiles.openReader(payload)) {
            rows = new ArrayList<>(reader.lines().toList());
        }
        var count = (ObjectNode) new ObjectMapper().readTree(rows.getLast());
        assertEquals("stage_load_interrupt_count", count.path("event").textValue());
        count.put("routine_zero_count", count.path("routine_zero_count").intValue() + 1);
        rows.set(rows.size() - 1, count.toString());
        try (var output = new GZIPOutputStream(Files.newOutputStream(payload))) {
            output.write((String.join("\n", rows) + "\n").getBytes(StandardCharsets.UTF_8));
        }
        var failure = assertThrows(AssertionError.class, () -> replayCampaign(altered, disc));
        assertTrue(failure.getMessage().contains("R12A first completed stage clock at BK2 row 6948"),
                failure::getMessage);
    }

    private static void replayCampaign(Path directory, Path discPath) throws Exception {
        replayCampaign(directory, discPath, null);
    }

    private static void replayCampaign(Path directory, Path discPath, String loadTimeMode) throws Exception {
        replayCampaign(directory, discPath, loadTimeMode, () -> {});
    }

    private static void replayCampaign(Path directory, Path discPath, String loadTimeMode,
                                       Runnable afterReplay, CdStageObjectCheck... objectChecks) throws Exception {
        String name = directory.getFileName().toString();
        var manifest = TraceRunManifest.load(directory.resolve("run_manifest.json"));
        Path movie = directory.resolve(manifest.sourceBk2());

        var module = new SonicCdGameModule();
        var replay = CdRunReplaySession.prepare(directory, movie, module);
        var first = replay.firstStage();
        boolean recordedTitle = replay.startsAtTitle();
        boolean attract = replay.isAttractDemo();
        boolean savedRun = replay.startsFromBackupRam();
        if (!savedRun) {
            assertEquals(CdStagePayload.R11A, first.payload(), "New Game's first stage");
        }
        GameServices.configuration().setSessionOverride(SonicConfiguration.AUDIO_ENABLED, false);
        GameServices.configuration().setSessionOverride(SonicConfiguration.LOAD_TIME_SIMULATION,
                loadTimeMode != null ? loadTimeMode : recordedTitle || savedRun ? "PROFILED" : "NONE");
        if (savedRun) {
            GameServices.configuration().setSessionOverride(SonicConfiguration.LEVEL_SELECT_ON_STARTUP, false);
        }
        var disc = DISC.borrow(discPath);
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.useOriginalRecordingForNextBoot();
            boot.setBootToTitle(recordedTitle || savedRun);
            if (!recordedTitle) {
                boot.setModuleDecorator(host -> {
                    try {
                        replay.prepareFirstStageLoad(host, disc);
                        return host;
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
            }
            var loop = savedRun ? boot.boot(disc, module, 0, 0)
                    : boot.boot(disc, module, first.level().zone(), first.level().act());
            var activeModule = GameServices.module();
            var runtime = com.openggf.game.session.SessionManager.getCurrentGameplayMode();
            if (savedRun) {
                replay.installDiscWork(runtime);
                stepSavedMovieTitle(loop, replay, first, activeModule.getGameService(CdSceneCoordinator.class));
                first.validateLoadedStage();
            } else if (!recordedTitle) {
                first.validateLoadedStage();
                // Stand in for the already-completed title selection on legacy cold-stage runs.
                HostedGameMedia.of(activeModule).declareRunPastTrace(activeModule);
                activeModule.onNewGameFromTitle(GameServices.gameState());
            }
            if (!savedRun) replay.installDiscWork(runtime);
            try (var ignored = RecordedInputOwnership.acquire(loop.getInputHandler())) {
                var binder = CdStageTraceComparison.binder();
                var movieInputs = first.movie();
                Bk2FrameInput previous = recordedTitle || replay.movieRow() == 0 ? null
                        : movieInputs.getFrame(replay.movieRow() - 1);
                CdLevel current = level();
                RecordingFrameDriver stageDriver = recordedTitle ? null
                        : stageDriver(first.movie(), first.movieOffset());
                String firstMismatch = null;
                int gapRows = 0;
                int lostVInts = 0;
                BitSet compared = new BitSet();
                var scene = activeModule.getGameService(CdSceneCoordinator.class);
                while (!replay.isComplete()) {
                    int cursor = replay.movieRow();
                    Bk2FrameInput input = movieInputs.getFrame(cursor);
                    if (replay.mode() == GameMode.TITLE_SCREEN && !replay.segmentComplete()) {
                        var screen = (CdTitleScreen) activeModule.getTitleScreenProvider();
                        var prior = previous;
                        String mismatch = replay.stepTitleRow(screen, () -> stepProgram(loop, input, prior));
                        previous = input;
                        assertNull(mismatch, "Sonic CD title mismatch");
                        compared.set(cursor);
                        continue;
                    }
                    if (replay.segmentComplete() && (attract || replay.isEndingReturn()) && replay.isTransitionToTitle()) {
                        var screen = (CdTitleScreen) activeModule.getTitleScreenProvider();
                        var prior = previous;
                        assertNull(replay.stepTitleTransitionRow(screen, () -> stepProgram(loop, input, prior)),
                                "Sonic CD attract title return mismatch");
                        if (!replay.segmentComplete() || replay.isComplete()) compared.set(cursor);
                        previous = input;
                        continue;
                    }
                    if (replay.segmentComplete()) {
                        CdStagePayload destination = null;
                        replay.beginTransitionRow();
                        long loadGeneration = GameServices.level().getCompletedProductionLoadGeneration();
                        stepProgram(loop, input, previous);
                        previous = input;
                        CdLevel loaded = level();
                        if (loop.getCurrentGameMode() == GameMode.LEVEL && loaded != null && loaded != current
                                && GameServices.level().getCompletedProductionLoadGeneration() != loadGeneration) {
                            destination = loaded.payload();
                            current = loaded;
                        }
                        var special = special(loop);
                        var results = results(loop);
                        GameMode entered = special != null && special.frameCount() == 1 ? GameMode.SPECIAL_STAGE
                                : results != null && results.frameCount() == 1 ? GameMode.SPECIAL_STAGE_RESULTS : null;
                        if (!replay.consumeTransitionRow(destination, entered)) {
                            gapRows++;
                            continue;
                        }
                        System.out.printf("%s consumed %d gap rows and admitted %s %s at BK2 row %d%n",
                                name, gapRows, replay.mode(), destination == null ? "" : destination.name(), cursor);
                        gapRows = 0;
                        if (destination != null) {
                            assertNull(replay.compareTimeStonesAtReturn(scene.timeStones()), "Sonic CD campaign carry");
                            stageDriver = stageDriver(first.movie(), cursor);
                        } else {
                            String mismatch = replay.commitSpecialProgramRow(special, results);
                            assertNull(mismatch, "Sonic CD special program mismatch");
                            compared.set(cursor);
                            continue;
                        }
                    }
                    if (replay.mode() != GameMode.LEVEL) {
                        var logicalInput = RecordedInputSnapshots.fromBk2(input, previous);
                        replay.stepSpecialProgramRow(special(loop), () -> {
                            loop.getInputHandler().setLogicalOverride(logicalInput);
                            loop.step();
                        });
                        previous = input;
                        String mismatch = replay.commitSpecialProgramRow(special(loop), results(loop));
                        assertNull(mismatch, "Sonic CD special program mismatch");
                        compared.set(cursor);
                        continue;
                    }
                    var stage = replay.stage();
                    var row = stage.prepareNextRow();
                    int mask = switch (row.admission()) {
                        case MAIN_LOOP -> {
                            if (!attract) yield stepMainLoop(stageDriver);
                            stepProgram(loop, input, previous);
                            yield stageDriver.consumeRecordingFrameInputOnly();
                        }
                        case VBLANK_ONLY -> stageDriver.skipFrameFromRecording();
                        case LOADED_ROW_ZERO, UNSERVICED_VBLANK -> stageDriver.consumeRecordingFrameInputOnly();
                    };
                    if (row.admission() == Admission.MAIN_LOOP
                            || row.admission() == Admission.LOADED_ROW_ZERO) {
                        previous = input;
                    }
                    assertSame(current, level(), "Unexpected stage load during comparable movie row " + cursor);
                    assertEquals(movieInputs.getFrameCount() - cursor - 1, stageDriver.getRecordingFramesRemaining(),
                            "Stage driver must consume exactly one physical BK2 row " + cursor);
                    replay.commitStageRow(row, mask);
                    var sonic = GameServices.sprites().getMainPlayable();
                    if (attract) {
                        assertEquals(row.raw().gameplayFrameCounter(),
                                GameServices.level().getFrameCounter() & 0xFFFF,
                                "Demo completed level iteration at BK2 row " + cursor);
                    }
                    if (row.index() == 0) {
                        assertEquals(CdStageTraceComparison.expected(stage.trace(), row).rings(),
                                sonic.getRingCount(), stage.payload() + " entry rings");
                    }
                    if (row.index() == 0 && (stage != first || savedRun || recordedTitle)) {
                        assertTrue(stage.timingObserved(), stage.payload() + " must observe V-INT entries");
                        assertEquals(row.raw().vblankCounter(),
                                GameServices.level().getObjectManager().getVblaCounter() & 0xFFFF,
                                stage.payload() + " first completed stage clock at BK2 row " + cursor);
                    } else if ((savedRun || attract) && row.index() > 0
                            && row.raw().vblankCounter() != stage.trace().getFrame(row.index() - 1).vblankCounter()) {
                        assertEquals(row.raw().vblankCounter(),
                                GameServices.level().getObjectManager().getVblaCounter() & 0xFFFF,
                                stage.payload() + " completed V-INT counter at BK2 row " + cursor);
                    }
                    if (savedRun) {
                        if (row.index() == 0) lostVInts = 0;
                        if (row.admission() == Admission.UNSERVICED_VBLANK) lostVInts++;
                        if (stage.isComplete()) {
                            System.out.printf("%s consumed %d physical rows and observed %d lost V-INTs%n",
                                    stage.payload(), stage.trace().frameCount(), lostVInts);
                        }
                    }
                    var comparison = CdStageTraceComparison.compareRow(binder, stage.trace(), row, sonic);
                    if (comparison == null) continue;
                    compared.set(cursor);
                    if (comparison.hasError() && firstMismatch == null) {
                        firstMismatch = stage.payload() + " at BK2 row " + cursor + " " + comparison.divergentFields();
                        System.out.println("First Sonic CD level mismatch: " + firstMismatch);
                    }
                    for (var check : objectChecks) {
                        if (firstMismatch != null) break;
                        firstMismatch = check.mismatch(stage, row);
                    }
                }
                replay.verifyDiscWorkComplete();
                assertEquals(movieInputs.getFrameCount(), replay.movieRow());
                assertNull(firstMismatch, "Sonic CD run comparison mismatch");
                afterReplay.run();
                recordCompletedRun(directory, manifest, compared);
                System.out.printf("%s verified destination entry and consumed %d BK2 rows after cold launch%n",
                        name, replay.movieRow() - manifest.segments().getFirst().bk2FrameOffset());
            }
        }
    }

    private static void recordCompletedRun(Path directory, TraceRunManifest manifest, BitSet compared)
            throws IOException {
        for (var segment : manifest.segments()) {
            int first = segment.bk2FrameOffset();
            int count = compared.get(first, first + segment.traceFrameCount()).cardinality();
            TraceFleetCoverage.record(directory.resolve(segment.dir()), "chain", count, true, 0);
        }
    }

    private static void stepSavedMovieTitle(com.openggf.GameLoop loop, CdRunReplaySession replay,
                                            com.openggf.trace.replay.CdStageReplaySession first,
                                            CdSceneCoordinator scene) {
        int row = 0;
        long generation = GameServices.level().getCompletedProductionLoadGeneration();
        try (var ignored = RecordedInputOwnership.acquire(loop.getInputHandler())) {
            Bk2FrameInput previous = null;
            for (; row <= first.movieOffset()
                    && GameServices.level().getCompletedProductionLoadGeneration() == generation; row++) {
                replay.beginContinueRow(row);
                Bk2FrameInput input = first.movie().getFrame(row);
                stepProgram(loop, input, previous);
                previous = input;
            }
        }
        assertTrue(GameServices.level().getCompletedProductionLoadGeneration() != generation,
                "Saved movie must complete the production Continue load");
        assertEquals(first.movieOffset(), row - 1, "Continue must run the first $08 on its physical movie row");
        assertEquals(GameMode.LEVEL, loop.getCurrentGameMode(), "Saved movie must reach its first stage through the title");
        assertTrue(scene.route().contains("title exit " + com.openggf.game.soniccd.program.CdProgramFlow.EXIT_LOAD_GAME),
                "Saved movie must choose Continue");
        System.out.printf("Sonic CD Continue entered %s on engine BK2 row %d (first native sample %d)%n",
                first.payload(), row - 1, first.movieOffset());
    }

    private static void stepProgram(com.openggf.GameLoop loop, Bk2FrameInput input, Bk2FrameInput previous) {
        loop.getInputHandler().setLogicalOverride(RecordedInputSnapshots.fromBk2(input, previous));
        loop.step();
    }

    private static CdSpecialStageSession special(com.openggf.GameLoop loop) {
        return loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE
                && loop.getActiveSpecialStageProvider() instanceof CdSpecialStageProvider provider
                ? provider.session() : null;
    }

    private static CdSpecialStageResults results(com.openggf.GameLoop loop) {
        return loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE_RESULTS
                && loop.getResultsScreen() instanceof CdSpecialStageResults results ? results : null;
    }

    private static CdLevel level() {
        var levels = GameServices.levelOrNull();
        return levels != null && levels.getCurrentLevel() instanceof CdLevel cd ? cd : null;
    }

    private static int stepMainLoop(RecordingFrameDriver driver) {
        for (int attempt = 0; attempt < 4096; attempt++) {
            int input = driver.stepFrameFromRecording();
            if (driver.getLastFrameResult() != LevelFrameResult.SETUP_ONLY) return input;
        }
        throw new IllegalStateException("Sonic CD stage setup did not admit a BK2 row");
    }

    private static RecordingFrameDriver stageDriver(com.openggf.debug.playback.Bk2Movie movie, int offset) {
        var driver = new RecordingFrameDriver(GameServices.sprites().getMainPlayable());
        driver.setBk2Movie(movie, offset);
        return driver;
    }
}
