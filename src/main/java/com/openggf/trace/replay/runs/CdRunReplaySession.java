package com.openggf.trace.replay.runs;

import com.openggf.serialization.EngineMappers;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdDiscWork;
import com.openggf.game.soniccd.CdLevelVIntCounter;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.title.CdTitleProgram;
import com.openggf.game.soniccd.title.CdTitleScreen;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.game.soniccd.CdNativeFile;
import com.openggf.game.soniccd.CdStageDemo;
import com.openggf.game.soniccd.CdPeriod;
import com.openggf.game.soniccd.special.CdSpecialStageResults;
import com.openggf.game.soniccd.special.CdSpecialStageResultsSetup;
import com.openggf.game.soniccd.special.CdSpecialStageProvider;
import com.openggf.game.soniccd.special.CdSpecialStageSession;
import com.openggf.game.soniccd.backupram.CdBackupRamHost;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.timetravel.CdTimeZone;
import com.openggf.game.timing.DiscWorkRole;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceRunManifest;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.trace.timing.CdTitleLagTimingPort;
import com.openggf.trace.timing.HardwareTimingSchedule;
import com.openggf.trace.timing.HardwareTimingStreamLoader;
import com.openggf.trace.timing.StageLoadInterruptCountReplayPort;
import com.openggf.trace.timing.HardwareTimingReplayPort;
import com.openggf.trace.timing.SpecialStageFadeTimingPort;
import com.openggf.trace.timing.SpecialResultsSetupTimingPort;
import com.openggf.trace.timing.TraceHardwareTimingBoundaryObserver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntConsumer;

/**
 * Physical BK2 cursor for a Sonic CD run. Its stages use the shared stage
 * admission policy. The caller runs the actual transition owners during a gap
 * and reports when a replacement level's load produced its first iteration.
 */
public final class CdRunReplaySession {
    private final TraceRunManifest manifest;
    private static final ObjectMapper JSON = EngineMappers.json().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private final List<Program> programs;
    private final Bk2Movie movie;
    private final int firstLevelIndex;

    private record Program(CdStageReplaySession stage, CdSpecialProgramReplay excursion,
                           Integer returnedTimeStones, SpecialStageFadeTimingPort fadeTiming,
                           CdTitleReplay title, CdTitleLagTimingPort titleLag) {
        int movieOffset() {
            if (title != null) return title.movieOffset();
            return stage == null ? excursion.movieOffset() : stage.movieOffset();
        }
        boolean isComplete() { return stage == null ? excursion.isComplete() : stage.isComplete(); }
        GameMode mode() {
            if (title != null) return GameMode.TITLE_SCREEN;
            return stage == null ? excursion.mode() : GameMode.LEVEL;
        }
    }
    private final HardwareTimingSchedule readiness;
    private final SpecialResultsSetupTimingPort resultsSetupTiming;
    private final CdBackupRamHost startupBackupRam;
    private CdSpecialStageProvider resultsSetupOwner;
    private final StageLoadInterruptCountReplayPort stageLoadCounts;
    private final List<HardwareTimingStreamLoader.StageLoadInterruptCount> stageLoadRecords;
    private CdLevelVIntCounter stageClockOwner;
    private HardwareTimingReplayPort readinessPort;
    private GameplayModeContext readinessRuntime;
    private int segment;
    private int movieRow;

    private CdRunReplaySession(TraceRunManifest manifest, List<Program> programs,
                               HardwareTimingStreamLoader.CdRunTiming timing, SpecialResultsSetupTimingPort resultsSetupTiming,
                               Bk2Movie movie, CdBackupRamHost startupBackupRam) {
        this.manifest = manifest;
        this.programs = List.copyOf(programs);
        this.readiness = timing.readiness();
        this.stageLoadRecords = timing.stageLoadCounts();
        this.stageLoadCounts = new StageLoadInterruptCountReplayPort(stageLoadRecords);
        this.resultsSetupTiming = resultsSetupTiming;
        this.startupBackupRam = startupBackupRam;
        this.movie = movie;
        this.firstLevelIndex = manifest.isCdAttractDemo() ? 2 : programs.getFirst().title() == null ? 0 : 1;
        this.movieRow = manifest.segments().getFirst().bk2FrameOffset();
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
        SpecialStageFadeTimingPort.load(root, 0, false);
        CdTitleLagTimingPort.load(root, 0, false);
        var gaps = manifest.transitions().stream().filter(edge -> "special_results".equals(edge.entryKind()))
                .map(edge -> new SpecialResultsSetupTimingPort.Gap(edge.modeChangeBk2Frame(),
                        manifest.segments().get(edge.toSegment()).bk2FrameOffset())).toList();
        var resultsSetupTiming = SpecialResultsSetupTimingPort.load(root, gaps, true);
        List<Program> programs = new ArrayList<>();
        CdStageReplaySession previousLevel = null;
        Bk2Movie movieInputs = null;
        String movieSha256 = null;
        CdBackupRamHost startupBackupRam = null;
        for (TraceRunManifest.Segment member : manifest.segments()) {
            Path directory = root.resolve(member.dir()).toRealPath();
            if (!directory.startsWith(root) || directory.equals(root)) {
                throw new IOException("Sonic CD run segment escapes its directory: " + member.dir());
            }
            var fadeTiming = SpecialStageFadeTimingPort.load(directory, member.traceFrameCount(),
                    "special_stage".equals(member.kind()));
            SpecialResultsSetupTimingPort.load(directory, List.of(), false);
            boolean titleMember = "title_screen".equals(member.kind());
            var lag = CdTitleLagTimingPort.load(directory, member.traceFrameCount(), titleMember);
            if (titleMember) {
                if (movieSha256 == null) movieSha256 = TraceFiles.sha256(movie);
                programs.add(new Program(null, null, null, fadeTiming,
                        CdTitleReplay.load(directory, member, manifest.sourceBk2(), movieSha256), lag));
                continue;
            }
            if (!"level".equals(member.kind())) {
                var excursion = CdSpecialProgramReplay.prepare(directory, member, manifest,
                        movieInputs, movieSha256);
                programs.add(new Program(null, excursion, null, fadeTiming, null, null));
                continue;
            }
            String stageMovieSha256 = media.traceStage(directory).movieSha256();
            if (stageMovieSha256 == null) {
                throw new IOException("Sonic CD run segment has no source BK2 hash: " + member.dir());
            }
            if (movieSha256 == null) movieSha256 = stageMovieSha256;
            if (previousLevel == null) {
                var hash = JSON.readTree(directory.resolve("metadata.json").toFile()).get("source_bk2_saveram_sha256");
                if (hash != null && (!hash.isTextual() || !hash.textValue().matches("[0-9a-f]{64}"))) {
                    throw new IOException("Invalid Sonic CD movie SaveRAM SHA-256");
                }
                startupBackupRam = CdBk2SaveStart.read(movie, hash == null ? null : hash.textValue()).orElse(null);
                if (startupBackupRam != null && !programs.isEmpty() && programs.getFirst().title() != null) {
                    throw new IOException("Recorded Sonic CD New Game title requires a blank movie start");
                }
            }
            TraceData trace = TraceData.load(directory);
            var stage = CdStageReplaySession.prepare(trace, movie, host);
            if (movieInputs == null) movieInputs = stage.movie();
            var key = stage.payload().stage();
            String programFile = manifest.isCdAttractDemo() && stage.payload() == CdStageDemo.R11A.payload()
                    ? "DEMO11A" : stage.payload().name();
            if (!member.stageFile().equals(programFile)
                    || member.bk2FrameOffset() != stage.movieOffset()
                    || member.traceFrameCount() != trace.frameCount()
                    || !member.traceProfile().equals(trace.metadata().traceProfile())
                    || !Objects.equals(manifest.sourceBk2(), trace.metadata().sourceBk2())
                    || !member.zoneId().equals(trace.metadata().zoneId())
                    || member.act() != key.actNumber()) {
                throw new IOException("Sonic CD run segment disagrees with its payload metadata: " + member.dir());
            }
            Integer returnedTimeStones = null;
            if (previousLevel != null) {
                var edge = manifest.transitions().get(programs.size() - 1);
                validateEdge(edge, previousLevel.payload(), stage.payload());
                if ("stage_exit".equals(edge.entryKind())) {
                    var value = JSON.readTree(directory.resolve("metadata.json").toFile()).path("time_stones");
                    if (!value.isIntegralNumber() || !value.canConvertToInt()
                            || value.intValue() < 0 || value.intValue() > 0x7F) {
                        throw new IOException("Invalid returning Sonic CD Time Stones observation: " + member.dir());
                    }
                    returnedTimeStones = value.intValue();
                }
            }
            programs.add(new Program(stage, null, returnedTimeStones, fadeTiming, null, null));
            previousLevel = stage;
        }
        if (movieInputs == null) {
            CdBk2SaveStart.read(movie, null);
            movieInputs = new Bk2MovieLoader().load(movie);
        }
        var last = manifest.segments().getLast();
        if (last.bk2FrameOffset() + last.traceFrameCount() != movieInputs.getFrameCount()) {
            throw new IOException("Sonic CD run must end on the final BK2 row");
        }
        var timing = HardwareTimingStreamLoader.loadDiscWork(root, manifest, startupBackupRam != null);
        if (!timing.readiness().hasRecordedInput()) {
            throw new IOException("Sonic CD continuous replay requires recorded disc work: " + root);
        }
        return new CdRunReplaySession(manifest, programs, timing, resultsSetupTiming, movieInputs, startupBackupRam);
    }

    /** Bind the prepared-load port before New Game or after standalone stage bootstrap. */
    public void installDiscWork(GameplayModeContext runtime) throws IOException {
        if (readinessPort != null) throw new IllegalStateException("Disc work is already installed");
        if (!(runtime.getWorldSession().getDataSource() instanceof CdDiscDataSource disc)) {
            throw new IOException("Recorded disc work requires the opened disc");
        }
        resultsSetupTiming.validateDiscIdentity(CdSpecialStageResultsSetup.fingerprint(
                disc.residentResultsProgramFingerprint()));
        validateDiscWork(disc);
        validateStageCountIdentity(disc);
        stageClockOwner = runtime.getWorldSession().getGameModule().getGameService(CdLevelVIntCounter.class);
        stageClockOwner.installStageLoadInterruptCountAdmission(stageLoadCounts);
        runtime.getRewindRegistry().register(stageLoadCounts);
        readinessPort = new HardwareTimingReplayPort(runtime.activateRecordedHardwareAdmission());
        readinessPort.install(readiness);
        runtime.setHardwareTimingBoundaryObserver(
                new TraceHardwareTimingBoundaryObserver(readinessPort).discWorkOnly());
        readinessRuntime = runtime;
        if (!resultsSetupTiming.setups().isEmpty()) {
            resultsSetupOwner = (CdSpecialStageProvider) runtime.getWorldSession().getGameModule().getSpecialStageProvider();
            resultsSetupOwner.installResultsSetupAdmission(resultsSetupTiming::admitResultsSetup);
        }
    }

    private void validateDiscWork(CdDiscDataSource disc) throws IOException {
        if (manifest.isCdOpeningReturn() || manifest.isCdAttractDemo()) {
            requireDiscIdentity(0, disc.programEntryFingerprint(CdNativeFile.OPENMAIN));
            requireDiscIdentity(1, CdDiscWork.resolve(disc.assets().entry(CdNativeFile.OPENSTM),
                    DiscWorkRole.STREAM_START).fingerprint());
            requireDiscIdentity(2, disc.programEntryFingerprint(CdNativeFile.TITLEMAIN));
            if (manifest.isCdAttractDemo()) {
                requireDiscIdentity(3, disc.programEntryFingerprint(CdStageDemo.R11A.file()));
                requireDiscIdentity(4, disc.programEntryFingerprint(CdNativeFile.TITLEMAIN));
            }
            return;
        }
        int ordinal = 0;
        if (startsFromBackupRam()) {
            var first = manifest.segments().getFirst();
            var edge = readiness.edges().get(ordinal++);
            if (edge.rawFrame() != first.bk2FrameOffset() || edge.boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                    || !edge.submissionFingerprint().equals(disc.stageEntryFingerprint(firstStage().payload()))) {
                throw new IOException("Disc work does not match the verified Continue program");
            }
        }
        for (var transition : manifest.transitions()) {
            if ("special_results".equals(transition.entryKind())) continue;
            if ("ending_return".equals(transition.entryKind())) {
                // HardwareTimingStreamLoader admitted exactly three ordered edges here. GameDone's ending
                // selects the stream; the production submission must name the same one, so either verified
                // stream identity is admitted here and a swapped identity fails at the readiness port.
                requireDiscIdentity(ordinal++, disc.programEntryFingerprint(CdNativeFile.ENDMAIN));
                String stream = readiness.edges().get(ordinal).submissionFingerprint();
                if (!stream.equals(streamFingerprint(disc, CdNativeFile.BADENDSTM))
                        && !stream.equals(streamFingerprint(disc, CdNativeFile.GOODENDSTM))) {
                    throw new IOException("Disc work does not match a verified ending stream at ordinal " + ordinal);
                }
                ordinal++;
                requireDiscIdentity(ordinal++, disc.programEntryFingerprint(CdNativeFile.TITLEMAIN));
                continue;
            }
            if (ordinal >= readiness.edges().size()) {
                throw new IOException("Missing disc work for verified destination " + transition.toSegment());
            }
            var edge = readiness.edges().get(ordinal++);
            var destination = programs.get(transition.toSegment());
            var fingerprint = destination.stage() == null
                    ? disc.programEntryFingerprint(CdNativeFile.SPECMAIN)
                    : disc.stageEntryFingerprint(destination.stage().payload());
            if (edge.boundary() != HardwareServiceBoundary.DISC_PROGRAM_ENTRY
                    || edge.rawFrame() != manifest.segments().get(transition.toSegment()).bk2FrameOffset()
                    || !fingerprint.equals(edge.submissionFingerprint())) {
                throw new IOException("Disc work does not match the verified program and service at ordinal " + edge.ordinal());
            }
        }
        if (ordinal != readiness.edges().size()) {
            throw new IOException("Disc work has no owner in this verified run plan");
        }
    }

    private void validateStageCountIdentity(CdDiscDataSource disc) throws IOException {
        int firstLoad = startsFromBackupRam() || startsAtTitle() ? 0 : 1;
        int ordinal = 0;
        for (int index = firstLoad; index < programs.size(); index++) {
            var stage = programs.get(index).stage();
            if (stage != null) {
                var record = stageLoadRecords.get(ordinal++);
                var fingerprint = manifest.isCdAttractDemo()
                        ? disc.programEntryFingerprint(CdStageDemo.R11A.file())
                        : disc.stageEntryFingerprint(stage.payload());
                if (!fingerprint.equals(record.loadFingerprint())) {
                    throw new IOException("Stage-load count disagrees with the verified stage program at ordinal "
                            + record.ordinal());
                }
            }
        }
    }

    public void beginContinueRow(int physicalRow) {
        if (readinessPort == null || !startsFromBackupRam() || segment != 0 || physicalRow > movieRow) {
            throw new IllegalStateException("Outside the represented Sonic CD Continue window");
        }
        readinessPort.beginRawFrame(physicalRow);
        stageLoadCounts.beginStageLoadCountRow(physicalRow);
    }

    private static String streamFingerprint(CdDiscDataSource disc, CdNativeFile stream) throws IOException {
        return CdDiscWork.resolve(disc.assets().entry(stream), DiscWorkRole.STREAM_START).fingerprint();
    }

    private void requireDiscIdentity(int ordinal, String fingerprint) throws IOException {
        if (!fingerprint.equals(readiness.edges().get(ordinal).submissionFingerprint())) {
            throw new IOException("Disc work does not match the verified "
                    + (manifest.isCdEndingReturn() ? "ending" : manifest.isCdAttractDemo() && ordinal >= 3 ? "attract" : "opening")
                    + " service at ordinal " + ordinal);
        }
    }

    /** The physical movie cursor owns the gap's dedicated readiness latch. */
    public void beginTransitionRow() {
        nextProgram();
        if (readinessPort == null) throw new IllegalStateException("Stage readiness is not installed");
        readinessPort.beginRawFrame(movieRow);
        stageLoadCounts.beginStageLoadCountRow(movieRow);
        resultsSetupTiming.beginResultsSetupRow(movieRow);
    }

    public void verifyDiscWorkComplete() {
        if (!isComplete()) throw new IllegalStateException("Sonic CD run is incomplete");
        if (readinessPort != null) {
            try {
                readinessPort.verifyRunComplete();
                stageLoadCounts.verifyStageLoadCountsComplete();
                resultsSetupTiming.verifyResultsSetupsComplete();
            } finally {
                readinessRuntime.setHardwareTimingBoundaryObserver(null);
                stageClockOwner.installStageLoadInterruptCountAdmission(null);
                readinessRuntime.getRewindRegistry().deregister(stageLoadCounts.key());
                if (resultsSetupOwner != null) resultsSetupOwner.installResultsSetupAdmission(null);
            }
        }
    }

    private static void validateEdge(TraceRunManifest.Transition edge, CdStagePayload source,
                                     CdStagePayload destination) throws IOException {
        var from = source.stage();
        var to = destination.stage();
        // RunR4 / RunR5 (IPX.asm:211-234) enter the next round's Present
        // act 1 after its predecessor's boss returns through RunBossLevel (IPX.asm:606-629).
        if ("level_advance".equals(edge.entryKind()) && from.actNumber() == 3
                && to.zone().ordinal() == from.zone().ordinal() + 1
                && to.actNumber() == 1 && to.period() == CdPeriod.PRESENT) {
            return;
        }
        boolean warp = "time_warp".equals(edge.entryKind());
        boolean matchingAct = to.actNumber() == from.actNumber() + (warp ? 0 : 1);
        boolean changedPeriod = CdTimeZone.of(from.period()) != CdTimeZone.of(to.period());
        if (from.zone() != to.zone() || !matchingAct || (warp && !changedPeriod)) {
            throw new IOException("Sonic CD " + edge.entryKind() + " disagrees with " + source + " -> " + destination);
        }
    }

    /** The campaign start stage. An opening-return run has no stage member. */
    public CdStageReplaySession firstStage() { return programs.get(firstLevelIndex).stage(); }
    public boolean startsAtTitle() { return programs.getFirst().title() != null; }
    public boolean isOpeningReturn() { return manifest.isCdOpeningReturn(); }
    public boolean isAttractDemo() { return manifest.isCdAttractDemo(); }
    public boolean isEndingReturn() { return manifest.isCdEndingReturn(); }
    public boolean isTransitionToTitle() { return nextProgram().title() != null; }
    public Bk2Movie movie() { return movie; }
    private boolean inTitle() { return programs.get(segment).title() != null; }
    public boolean startsFromBackupRam() { return startupBackupRam != null; }

    /** Attach the verified session save before IPX initializes the title or opens backup RAM. */
    public void prepareFirstStageLoad(GameModule host, CdDiscDataSource disc) throws IOException {
        if (startsAtTitle()) {
            throw new IllegalStateException("A recorded title run owns its startup");
        }
        if (startupBackupRam == null) {
            firstStage().prepareStageLoad(host, disc);
            return;
        }
        // Continue runs the production LevelStart, including its clock clear and load services.
        CdHostedMedia.requireUsa(disc);
        host.getGameService(CdSceneCoordinator.class).attachBackupRamHost(startupBackupRam, 0);
    }

    public int movieRow() { return movieRow; }
    public CdStageReplaySession stage() { return programs.get(segment).stage(); }
    public CdStageReplaySession destinationStage() { return nextProgram().stage(); }
    public boolean isComplete() { return segment == programs.size() - 1 && segmentComplete(); }
    public boolean segmentComplete() {
        var member = manifest.segments().get(segment);
        return inTitle() ? movieRow >= member.bk2FrameOffset() + member.traceFrameCount()
                : programs.get(segment).isComplete();
    }
    public GameMode mode() { return programs.get(segment).mode(); }

    /** Consume a physical title row. Lag deliberately leaves the pending ordinary title step untouched. */
    public String stepTitleRow(CdTitleScreen screen, Runnable ordinaryStep) {
        if (!inTitle() || segmentComplete() || screen.program() == null || screen.isExiting()) {
            throw new IllegalStateException("Sonic CD replay is outside an active TITLEM row at BK2 row " + movieRow);
        }
        var program = screen.program();
        var title = programs.get(segment);
        int row = movieRow - title.movieOffset();
        if (row == 0) program.prepareFirstTitleVSync();
        int routine = -1;
        if (!title.titleLag().admitTitleLag(row, !program.done())) {
            routine = program.armedVIntRoutine();
            ordinaryStep.run();
        }
        return compareTitleRow(program, routine);
    }

    /** Advance a returning-title transition and compare its first armed TITLEM service. */
    public String stepTitleTransitionRow(CdTitleScreen screen, Runnable ordinaryStep) throws IOException {
        if (!isTransitionToTitle()) {
            throw new IllegalStateException("Sonic CD replay is outside a transition to TITLEM");
        }
        beginTransitionRow();
        var before = screen.program();
        int routine = before == null ? -1 : before.armedVIntRoutine();
        boolean waitingForFirstService = before != null && before.servicedVInts() == 0;
        ordinaryStep.run();
        var after = screen.program();
        boolean entered = after == before && waitingForFirstService && after.servicedVInts() == 1;
        if (!consumeTransitionRow(null, entered ? GameMode.TITLE_SCREEN : null)) return null;
        return compareTitleRow(after, routine);
    }

    private String compareTitleRow(CdTitleProgram program, int routine) {
        String mismatch = programs.get(segment).title().compare(movieRow++, program.servicedVInts(), routine);
        if (mismatch != null) return mismatch;
        boolean endsWithExit = segment + 1 < programs.size() && segmentComplete();
        int exit = isOpeningReturn() || isAttractDemo() ? CdProgramFlow.EXIT_DEMO : CdProgramFlow.EXIT_NEW_GAME;
        if (program.done() != endsWithExit || program.done() && program.exitCode() != exit) {
            return "TITLEM at BK2 row " + (movieRow - 1) + " unexpected program return";
        }
        return null;
    }

    /**
     * Observe the next program's first production iteration. A prepared load,
     * an unserviced fade, or a results object that has yet to update has no entry.
     */
    public boolean consumeTransitionRow(CdStagePayload loaded, GameMode programEntered) throws IOException {
        var next = nextProgram();
        readinessPort.verifyDiscWorkRow();
        resultsSetupTiming.verifyResultsSetupRow();
        int expectedRow = next.movieOffset();
        GameMode observed = loaded != null ? GameMode.LEVEL : programEntered;
        if (observed != null && (observed != next.mode()
                || observed == GameMode.LEVEL && loaded != next.stage().payload())) {
            throw new IllegalStateException("Unexpected production entry " + observed + " " + loaded
                    + " at BK2 row " + movieRow + "; expected " + next.mode());
        }
        if (movieRow < expectedRow && observed == null) {
            movieRow++;
            return false;
        }
        if (movieRow != expectedRow || observed == null) {
            throw new IllegalStateException("BK2 row " + movieRow + " observed " + observed
                    + "; expected " + next.mode() + " first iteration at BK2 row " + expectedRow);
        }
        if (next.stage() != null) {
            if (isAttractDemo()) next.stage().validateLoadedDemo(CdStageDemo.R11A);
            else next.stage().validateLoadedStage();
        }
        segment++;
        return true;
    }

    private Program nextProgram() {
        if (isComplete() || !segmentComplete()) {
            throw new IllegalStateException("Sonic CD replay is outside a transition");
        }
        return programs.get(segment + 1);
    }

    /** Drive one already-entered special-program row on the physical movie cursor. */
    public void stepSpecialProgramRow(CdSpecialStageSession stage, Runnable step) {
        var program = programs.get(segment);
        if (program.excursion() == null || program.isComplete()) {
            throw new IllegalStateException("Sonic CD replay is outside a special-program row");
        }
        stepSpecialProgramRow(program.fadeTiming(), movieRow - program.movieOffset(), stage, step);
    }

    private static void stepSpecialProgramRow(SpecialStageFadeTimingPort timing, int row,
                                              CdSpecialStageSession stage, Runnable step) {
        if (timing.admitSpecialStageFadeLag(row, stage != null && stage.fadingIn())) {
            stage.serviceRecordedFadeLag(step);
        } else {
            step.run();
        }
    }

    /**
     * Film a single special stage from an entered session. Supply the movie's pad to one ordinary
     * frame and check the result exactly as in a run. The final pass can finish after the last
     * observation, before the results program starts.
     */
    public static IntConsumer specialStageRows(Path directory, CdSpecialStageSession stage, IntConsumer frame)
            throws IOException {
        directory = directory.toRealPath();
        Path root = directory.getParent();
        var run = TraceRunManifest.load(root.resolve("run_manifest.json"));
        if (!"scd".equals(run.game())) throw new IOException("Expected a Sonic CD run in " + root);
        run.validate(root);
        String name = directory.getFileName().toString();
        var member = run.segments().stream().filter(s -> "special_stage".equals(s.kind())
                && s.dir().equals(name)).findFirst()
                .orElseThrow(() -> new IOException("Not a Sonic CD special stage: " + name));
        Path path = root.resolve(run.sourceBk2()).normalize();
        if (!root.equals(path.getParent())) throw new IOException("Expected a movie in " + root);
        var movie = new Bk2MovieLoader().load(path);
        var replay = CdSpecialProgramReplay.prepare(directory, member, run, movie, TraceFiles.sha256(path));
        var timing = SpecialStageFadeTimingPort.load(directory, member.traceFrameCount(), true);
        return row -> {
            if (stage.frameCount() != row || stage.ended()
                    || row >= member.traceFrameCount() + CdSpecialStageSession.FRAMES_PER_UPDATE - 1
                    || member.bk2FrameOffset() + row >= movie.getFrameCount()) {
                throw new IllegalStateException("No special-stage frame at row " + row);
            }
            int pad = CdSpecialProgramReplay.nativePad(movie.getFrame(member.bk2FrameOffset() + row));
            stepSpecialProgramRow(timing, row, stage, () -> frame.accept(pad));
            if (!replay.isComplete()) {
                String mismatch = replay.compareNext(stage, null);
                if (mismatch != null) throw new IllegalStateException(mismatch);
            }
            if (stage.ended() && !replay.isComplete()) throw new IllegalStateException("Early special-stage exit at row " + row);
        };
    }

    public String commitSpecialProgramRow(CdSpecialStageSession stage, CdSpecialStageResults results) {
        var mismatch = programs.get(segment).excursion().compareNext(stage, results);
        movieRow++;
        return mismatch;
    }

    public String compareTimeStonesAtReturn(int timeStones) {
        return compareReturnedTimeStones(movieRow, programs.get(segment).returnedTimeStones(), timeStones);
    }

    static String compareReturnedTimeStones(int bk2Row, Integer expected, int observed) {
        return expected == null || expected == observed ? null
                : "Return at BK2 row " + bk2Row + " time_stones expected 0x%02X, actual 0x%02X"
                        .formatted(expected, observed);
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
