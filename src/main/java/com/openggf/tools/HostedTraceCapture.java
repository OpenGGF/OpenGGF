package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.LevelFrameResult;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.control.RecordedInputOwnership;
import com.openggf.game.GameMode;
import com.openggf.graphics.GraphicsManager;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glFinish;
import com.openggf.capture.AudioFrameTap;
import com.openggf.capture.BackpressurePolicy;
import com.openggf.capture.CaptureRecorder;
import com.openggf.capture.CapturedFrame;
import com.openggf.capture.FfmpegEncoder;
import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.EngineServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.catalog.TraceEntry;
import com.openggf.trace.live.LiveTraceComparator;
import com.openggf.trace.replay.CdStageReplaySession;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

/** Sonic CD stage capture, with presentation and a live tail around the shared replay. */
final class HostedTraceCapture {
    private static final DateTimeFormatter UTC_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");
    private static final int SCREEN_WIDTH = 320;
    /** Rows a clip may run past the last trace row: the production loop carries on from the movie. */
    private static final int MAX_TAIL_ROWS = 2000;

    private final Path dir;
    private final Path moviePath;
    private final TraceData trace;
    private final GameModule module;
    private final HostedGameMedia media;

    private HostedTraceCapture(Path dir, Path moviePath, TraceData trace, GameModule module, HostedGameMedia media) {
        this.dir = dir;
        this.moviePath = moviePath;
        this.trace = trace;
        this.module = module;
        this.media = media;
    }

    /** Resolves a direct stage directory or a stage discovered by the shared catalog. */
    static HostedTraceCapture resolve(Path dir, Path catalogMovie, Path movieOverride) throws IOException {
        if (!Files.isRegularFile(dir.resolve("metadata.json"))) {
            return null;
        }
        TraceMetadata meta = TraceMetadata.load(dir.resolve("metadata.json"));
        GameModule module;
        try {
            module = hostedModule(String.valueOf(meta.game()));
        } catch (IllegalArgumentException unknown) {
            throw new IllegalArgumentException("Trace " + dir + " names game '" + meta.game()
                    + "', which no stock game module hosts");
        }
        HostedGameMedia media = HostedGameMedia.of(module);
        if (media == null) {
            return null;
        }
        Path movie = movieOverride != null ? movieOverride : catalogMovie;
        if (movie == null) {
            movie = findMovie(dir, meta);
        }
        if (movie == null || !Files.isRegularFile(movie)) {
            throw new IllegalArgumentException("Trace " + dir + " has no movie: pass --movie <file.bk2>"
                    + (movie == null ? "" : " (" + movie + " is not a file)"));
        }
        return new HostedTraceCapture(dir, movie, TraceData.load(dir), module, media);
    }

    /**
     * The stock module of a game without a cartridge ROM, or null for a cartridge game (whose
     * module is not constructed, so its capture path is untouched).
     */
    static GameModule hostedModule(String game) {
        GameId id = GameId.fromCode(game);
        try {
            id.romGame();
            return null;
        } catch (IllegalStateException noCartridge) {
            if (id == GameId.STANDALONE) {
                throw new IllegalArgumentException("The standalone host has no stock game module", noCartridge);
            }
            return GameModuleRegistry.createStockModule(id);
        }
    }

    private static Path findMovie(Path dir, TraceMetadata metadata) throws IOException {
        String source = metadata.sourceBk2();
        if (dir.getParent() != null && source != null && !source.isBlank()) {
            Path name = Path.of(source);
            if (!name.isAbsolute() && name.equals(name.getFileName())) {
                Path shared = dir.getParent().resolve("_movies").resolve(name);
                if (Files.isRegularFile(shared)) {
                    return shared;
                }
            }
        }
        List<Path> own;
        try (Stream<Path> files = Files.list(dir)) {
            own = files.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().endsWith(".bk2")).toList();
        }
        if (own.size() == 1) return own.getFirst();
        Path beside = dir.getParent() == null ? null : dir.getParent().resolve("movie.bk2");
        return beside != null && Files.isRegularFile(beside) ? beside : null;
    }

    void run(TraceCaptureTool.Args args, TraceCaptureDimensions dimensions) throws Exception {
        TraceMetadata meta = trace.metadata();
        boolean verifyOnly = args.verifyFrames() != null;
        int[] window = args.clip() == null ? null : TraceCaptureTool.parseFrameWindow(args.clip());
        if (args.clip() != null && window == null) {
            throw new IllegalArgumentException("A " + meta.game() + " trace supports only --clip frames:START:END");
        }
        if (window != null && window[1] >= trace.frameCount() + MAX_TAIL_ROWS) {
            throw new IllegalArgumentException("clip end exceeds the trace row count (" + trace.frameCount()
                    + ") by more than " + MAX_TAIL_ROWS + " rows");
        }
        CdStageReplaySession session = CdStageReplaySession.prepare(trace, moviePath, module);
        var level = session.level();
        TraceEntry entry = new TraceEntry(dir, meta.game(), level.zone(), level.act(), trace.frameCount(),
                session.movieOffset(), meta.preTraceOscillationFrames(),
                new SelectedTeam(meta.recordedMainCharacter(), meta.recordedSidekicks()), moviePath, meta);
        TraceCaptureDimensions presentationDimensions = verifyOnly
                ? TraceCaptureDimensions.resolve(SCREEN_WIDTH, 1) : dimensions;
        System.out.println(TraceCaptureTool.captureSetupSummary(entry, args, presentationDimensions, verifyOnly));
        System.out.println("Capturing trace: " + entry.dir() + " (" + entry.gameId() + " zone=" + level.zone()
                + " act=" + level.act() + ", movie " + entry.bk2Path() + ")");

        GameDataSource source = media.openConfiguredMedia();
        try (AutoCloseable closeSource = () -> { if (source instanceof AutoCloseable c) c.close(); }) {
            session.prepareStageLoad(module, source);
            var configuration = GameServices.configuration();
            var callerPresentation = TraceCapturePresentationSetup.snapshot(configuration);
            TraceReplaySessionBootstrap.prepareConfiguration(trace, meta);
            try (var presentation = TraceCapturePresentationSetup.open(configuration, presentationDimensions,
                         callerPresentation, GameServices.audio(), args.fps())) {
                if (!args.nativeSpriteLimits()) {
                    presentation.disableNativeSpriteLimits();
                }
                try (HeadlessGameBoot boot = verifyOnly ? verificationBoot() : new HeadlessGameBoot(
                        dimensions.physicalWidth(), dimensions.physicalHeight(),
                        dimensions.logicalWidth(), dimensions.logicalHeight(),
                        SCREEN_WIDTH, TraceCaptureDimensions.LOGICAL_HEIGHT)) {
                    boot.useOriginalRecordingForNextBoot();
                    GameLoop loop = boot.boot(source, module, level.zone(), level.act());
                    session.validateLoadedStage();
                    RecordingFrameDriver driver = new RecordingFrameDriver(
                            GameServices.camera().getFocusedSprite(), () -> loop);
                    driver.setBk2Movie(session.movie(), session.movieOffset());
                    Replay replay = new Replay(session, driver);

                    if (verifyOnly) {
                        verify(replay, args.verifyFrames());
                    } else {
                        capture(args, dimensions, window, entry, replay, loop, session.movie());
                    }
                }
            }
        }
    }

    private static HeadlessGameBoot verificationBoot() {
        return new HeadlessGameBoot(SCREEN_WIDTH, TraceCaptureDimensions.LOGICAL_HEIGHT,
                EngineServices.current(), new HeadlessGameBoot.NativeGlLifecycle() {
                    @Override
                    public void initialize(HeadlessGameBoot boot) {
                        GameServices.graphics().initHeadless();
                    }

                    @Override
                    public void close(HeadlessGameBoot boot) {
                        // No native context was opened.
                    }
                });
    }

    private void verify(Replay replay, int[] frames) {
        int max = java.util.Arrays.stream(frames).max().orElse(-1);
        java.util.Set<Integer> wanted = new java.util.HashSet<>();
        for (int f : frames) wanted.add(f);
        System.out.println("=== VERIFY trajectory ===");
        for (int row = 0; row <= max && row < trace.frameCount(); row++) {
            replay.drive();
            if (wanted.contains(row)) {
                AbstractPlayableSprite sprite = GameServices.camera().getFocusedSprite();
                System.out.printf("VERIFY row=%d x=%04X y=%04X camera=%04X,%04X%n", row,
                        sprite.getCentreX() & 0xFFFF, sprite.getCentreY() & 0xFFFF,
                        GameServices.camera().getX() & 0xFFFF, GameServices.camera().getY() & 0xFFFF);
            }
        }
        replay.printDivergence();
        System.out.println("=== VERIFY complete ===");
    }

    private void capture(TraceCaptureTool.Args args, TraceCaptureDimensions dimensions, int[] window,
                         TraceEntry entry, Replay replay, GameLoop loop, Bk2Movie movie) throws Exception {
        String timestamp = ZonedDateTime.now(ZoneOffset.UTC).format(UTC_STAMP);
        String label = entry.dir().getParent() != null && "trace".equals(entry.dir().getFileName().toString())
                ? entry.dir().getParent().getFileName().toString() : entry.dir().getFileName().toString();
        FfmpegEncoder encoder = new FfmpegEncoder(FfmpegEncoder.findFfmpeg().map(Path::toString).orElse("ffmpeg"), 1);
        SonicConfigurationService config = GameServices.configuration();
        encoder.setCodecs(args.codec(), config.getString(SonicConfiguration.CAPTURE_AUDIO_CODEC),
                config.getInt(SonicConfiguration.CAPTURE_ENCODER_THREADS),
                config.getString(SonicConfiguration.CAPTURE_ENCODER_PRESET));
        encoder.setCommandOverrides(config.getString(SonicConfiguration.CAPTURE_FFMPEG_PASS1_ARGS),
                config.getString(SonicConfiguration.CAPTURE_FFMPEG_PASS2_ARGS));
        CaptureRecorder recorder = new CaptureRecorder(encoder, BackpressurePolicy.BLOCK, 8, args.outDir(), label,
                timestamp, config.getString(SonicConfiguration.CAPTURE_CONTAINER));
        GlReadPixelsGrabber grabber = new GlReadPixelsGrabber(dimensions.physicalWidth(), dimensions.physicalHeight());
        int sampleRate = GameServices.audio().outputSampleRate();
        int frameRate = GameServices.audio().presentationFrameRate();
        var audioLease = GameServices.audio().beginLiveCaptureAudio(frameRate);
        AudioFrameTap audioTap = audioLease::drainPresentationFrame;
        try {
            recorder.start(dimensions.physicalWidth(), dimensions.physicalHeight(), frameRate, sampleRate);
        } catch (Throwable failedToOpen) {
            audioLease.close();
            throw failedToOpen;
        }
        TraceCaptureTool.HeadlessOuterAudioFrames audio = new TraceCaptureTool.HeadlessOuterAudioFrames(audioTap);
        TraceCaptureLagFrames lagFrames = args.skipLagFrames()
                ? TraceCaptureLagFrames.skipHostedLagFrames() : TraceCaptureLagFrames.KEEP;
        short[] pcm = new short[16384];
        long captured = 0;
        boolean succeeded = false;
        try (TraceCaptureStateWriter state = new TraceCaptureStateWriter(args.outDir())) {
            int first = window == null ? 0 : window[0];
            int last = window == null ? trace.frameCount() - 1 : window[1];
            TailDrive tail = new TailDrive(loop, module, media, movie, trace.metadata().bk2FrameOffset());
            for (int row = 0; row <= last; row++) {
                if (row < trace.frameCount()) {
                    TraceExecutionPhase phase = replay.drive();
                    if (lagFrames.skips(phase, trace, row)) {
                        if (row >= first) {
                            lagFrames.skipped(row);
                        }
                        continue;
                    }
                } else {
                    tail.step(row);
                }
                audio.presentOuterFrame();
                if (row < first) {
                    audio.discardPresented();
                    continue;
                }
                if (row < trace.frameCount()) {
                    TraceReplayDrive.renderFrame(dimensions.logicalWidth());
                } else {
                    tail.render(dimensions.logicalWidth());
                }
                byte[] rgba = grabber.grab();
                int samples = audio.drainCaptured(pcm);
                state.row(captured, row, row < trace.frameCount() ? "LEVEL" : tail.mode().name());
                recorder.submit(new CapturedFrame(rgba, dimensions.physicalWidth(), dimensions.physicalHeight(),
                        pcm, samples, captured++));
                lagFrames.filmed(row);
            }
            TraceCaptureTool.requireCapturedFrames(captured);
            succeeded = true;
        } finally {
            try {
                if (succeeded) {
                    Path out = recorder.stop();
                    System.out.println("Captured " + captured + " frames -> " + out.toAbsolutePath()
                            + (lagFrames.skipping() ? "" : window == null ? " (video frame N = trace row N)"
                            : " (video frame N = trace row N + " + window[0] + ")"));
                    if (lagFrames.skipping()) {
                        System.out.println("clip: left out " + lagFrames.skippedRows().size()
                                + " lag frame(s) at trace rows " + lagFrames.skippedRows());
                        System.out.println("clip: output frame -> trace row: " + lagFrames.describeFrameRows());
                    }
                    replay.printDivergence();
                    Path manifest = TraceCaptureTool.publishCaptureManifest(out, entry, trace.metadata(), dimensions,
                            args.clip(), 0, lagFrames);
                    System.out.println("Output size: " + Files.size(out) + " bytes");
                    System.out.println("Capture manifest: " + manifest.toAbsolutePath());
                } else {
                    recorder.abort();
                }
            } finally {
                try {
                    audioLease.close();
                } finally {
                    grabber.close();
                }
            }
        }
    }

    private static final class Replay {
        private final CdStageReplaySession session;
        private final RecordingFrameDriver driver;
        private final LiveTraceComparator comparison;

        Replay(CdStageReplaySession session, RecordingFrameDriver driver) {
            this.session = session;
            this.driver = driver;
            comparison = LiveTraceComparator.forCdStage(session, () -> GameServices.camera().getFocusedSprite(),
                    null, null);
        }

        TraceExecutionPhase drive() {
            var row = session.step(() -> driver.stepFrameFromRecording(Replay::beginPaletteFrame),
                    () -> driver.getLastFrameResult() == LevelFrameResult.SETUP_ONLY,
                    driver::skipFrameFromRecording, driver::consumeRecordingFrameInputOnly);
            comparison.acceptCdStageRow(row);
            return row.phase();
        }

        void printDivergence() {
            System.out.printf("Trace comparison: %d/%d rows driven, %d error(s), %d warning(s)%n",
                    comparison.cursor(), session.trace().frameCount(), comparison.errorCount(), comparison.warningCount());
        }

        private static void beginPaletteFrame() {
            PaletteOwnershipRegistry registry = GameServices.paletteOwnershipRegistryOrNull();
            if (registry != null) registry.beginFrame();
        }
    }

    /**
     * Rows after the trace's last row. The recording ends at a level-frame boundary of the hosted run; what
     * follows (a warp, a fade, the next stage) belongs to the production game loop, which is stepped once per
     * row with the movie's own rows (neutral past the movie). Nothing is compared: the trace has no rows here,
     * and the hosted game declares how the run entered its stage before the first such row.
     */
    static final class TailDrive {
        private final GameLoop loop;
        private final GameModule module;
        private final HostedGameMedia media;
        private final Bk2Movie movie;
        private final int offset;
        private Bk2FrameInput previous;
        private boolean declared;

        TailDrive(GameLoop loop, GameModule module, HostedGameMedia media, Bk2Movie movie, int offset) {
            this.loop = loop;
            this.module = module;
            this.media = media;
            this.movie = movie;
            this.offset = offset;
        }

        /** The loop's mode, for the {@code mode} column of {@code state.csv}. */
        GameMode mode() {
            return loop.getCurrentGameMode();
        }

        void step(int row) {
            if (!declared) {
                media.declareRunPastTrace(module);
                declared = true;
            }
            int index = offset + row;
            Bk2FrameInput current = index < movie.getFrameCount() ? movie.getFrame(index)
                    : new Bk2FrameInput(index, 0, 0, false, 0, 0, false, "|..|........|........|");
            if (previous == null && index > 0) {
                previous = movie.getFrame(Math.min(index, movie.getFrameCount()) - 1);
            }
            try (var recorded = RecordedInputOwnership.acquire(loop.getInputHandler())) {
                loop.getInputHandler().setLogicalOverride(RecordedInputSnapshots.fromBk2(current, previous));
                previous = current;
                var ui = GameServices.graphics().getUiRenderPipeline();
                if (ui != null && !loop.ownsGameplayFadeLifecycle()) {
                    ui.updateFade();
                }
                loop.step();
            }
        }

        /** Draws the loop's current screen at {@code width}: the level, the title, or a native program screen. */
        void render(int width) {
            GraphicsManager graphics = GameServices.graphics();
            GameMode mode = loop.getCurrentGameMode();
            if (mode == GameMode.LEVEL) {
                TraceReplayDrive.renderFrame(width);
                return;
            }
            org.lwjgl.opengl.GL11.glViewport(0, 0, width, TraceCaptureDimensions.LOGICAL_HEIGHT);
            graphics.setViewport(0, 0, width, TraceCaptureDimensions.LOGICAL_HEIGHT);
            graphics.runPendingRenderThreadTasks();
            if (mode == GameMode.TITLE_SCREEN && !loop.isTitleEntryShowingLevel()) {
                var title = loop.getTitleScreenProvider();
                title.setClearColor();
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                title.draw();
                title.drawOverlay(new com.openggf.mods.ui.LevelOverlayCanvas(graphics,
                        graphics.getProjectionWidth(), graphics.getConfiguredScreenHeightPx()));
                graphics.flushScreenSpace();
            } else if (com.openggf.game.nativemenu.NativeMenuController.handles(mode)) {
                var screen = com.openggf.NativeMenuPresentationAccess.screen(loop);
                if (screen == null) throw new IllegalStateException("Native mode " + mode + " has no screen");
                screen.setClearColor();
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                graphics.resetForFixedFunction();
                screen.draw();
                graphics.flushScreenSpace();
            } else {
                throw new IllegalStateException("the tail of a clip reached mode " + mode + ", which no capture draws");
            }
            loop.renderHostedRunOverlay();
            var ui = graphics.getUiRenderPipeline();
            if (ui != null) ui.renderFadePass();
            loop.renderWorldPolicyOverlay();
            glFinish();
        }
    }
}
