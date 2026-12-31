package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.ModSubsystem;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.events.Sonic3kAIZEvents;
import com.openggf.capture.BackpressurePolicy;
import com.openggf.capture.CaptureRecorder;
import com.openggf.capture.CapturedFrame;
import com.openggf.capture.AudioFrameTap;
import com.openggf.capture.FfmpegEncoder;
import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFiles;
import com.openggf.trace.TraceFrame;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.catalog.TraceCatalog;
import com.openggf.trace.catalog.TraceEntry;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Command-line trace-capture driver. Boots a headless gameplay session against
 * a real ROM/GL context, deterministically replays a recorded trace using the
 * <em>same</em> bootstrap and per-frame drive that {@code AbstractTraceReplayTest}
 * uses (via {@link TraceReplaySessionBootstrap} + {@link RecordingFrameDriver} +
 * {@link TraceReplayBootstrap} phase logic), and records the rendered frames +
 * chip audio via {@link FfmpegEncoder} / {@link CaptureRecorder}, using the
 * configured capture container and codecs.
 *
 * <p>The capture used to drive frames through the live {@code GameLoop}/
 * {@code PlaybackDebugManager} playback path, which omits the P2/sidekick input
 * plumbing and the explicit phase loop that the trace-replay tests use. That
 * produced a capture run that desynced from the recorded (and ROM) trajectory
 * — e.g. AIZ rings 19 instead of the recorded 97 by the battleship loop. This
 * driver now reproduces the exact trace-faithful trajectory the tests validate.
 *
 * <p>Invocation (Maven):
 * <pre>
 *   mvn exec:java "-Dexec.mainClass=com.openggf.tools.TraceCaptureTool" \
 *       "-Dexec.args=--trace aiz1 --out-dir target/trace-videos"
 * </pre>
 *
 * <p>Output: {@code &lt;out-dir&gt;/capture-&lt;label&gt;-&lt;UTC&gt;.&lt;container&gt;},
 * using {@code capture.container}. Frame index equals trace gameplay-comparison
 * index, so frame N is trace frame N.
 *
 * <p>{@code --verify} runs the same bootstrap + drive headlessly with NO GL
 * capture and prints the player rings + camera_x at requested trace frames, so
 * trace-faithfulness can be confirmed before a full capture.
 *
 * <p>The capture records music and sound effects at full level whatever volumes
 * the player saved. {@code --no-music} silences the music and keeps the sound
 * effects: a sound-effects stem of the recorded run, for a film that lays its
 * own music over the footage. The picture is the same either way.
 *
 * <p>A {@code --clip frames:START:END} window films every row the original
 * displayed, its lag frames included, so the picture repeats where the original
 * could not keep up. {@code --skip-lag-frames} leaves those rows out of the
 * picture and the sound; see {@link TraceCaptureLagFrames}.
 */
public final class TraceCaptureTool {

    private static final int SCREEN_WIDTH = 320;
    private static final int SCREEN_HEIGHT = TraceCaptureDimensions.LOGICAL_HEIGHT;

    private static final DateTimeFormatter UTC_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    TraceCaptureTool() {
    }

    /**
     * Parsed CLI arguments. Unspecified {@code --width}, {@code --scale}, {@code --fps},
     * {@code --codec}, and {@code --out-dir} fall back to the {@code CAPTURE_*}
     * config defaults.
     */
    public record Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                       boolean showGhosts, int[] verifyFrames,
                       String clip, int tailFrames, boolean nativeSpriteLimits, Path movie, boolean showGameHud,
                       boolean noMusic, boolean skipLagFrames) {

        /** Without a lag-frame choice: the original's lag frames are filmed. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames,
                    boolean nativeSpriteLimits, Path movie, boolean showGameHud, boolean noMusic) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames,
                    nativeSpriteLimits, movie, showGameHud, noMusic, false);
        }

        /** Without a movie or HUD choice: a catalogue trace with the HUD drawn. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames,
                    boolean nativeSpriteLimits, boolean noMusic, boolean skipLagFrames) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames,
                    nativeSpriteLimits, null, true, noMusic, skipLagFrames);
        }

        /** Without a music choice: music and sound effects both at full level. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames,
                    boolean nativeSpriteLimits, Path movie, boolean showGameHud) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames,
                    nativeSpriteLimits, movie, showGameHud, false);
        }

        /** Without a movie or HUD choice: a catalogue trace with the HUD drawn. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames,
                    boolean nativeSpriteLimits, boolean noMusic) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames,
                    nativeSpriteLimits, null, true, noMusic);
        }

        /** Without a sprite-limit choice: native dropout stays on for ROM image comparison. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames, true, null, true);
        }

        /** Without a HUD choice: the game HUD is drawn. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames,
                    boolean nativeSpriteLimits, Path movie) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames,
                    nativeSpriteLimits, movie, true);
        }

        /** Without a music choice: the capture records music and sound effects together. */
        public Args(String trace, Path outDir, int width, int scale, int fps, String codec,
                    boolean showGhosts, int[] verifyFrames, String clip, int tailFrames,
                    boolean nativeSpriteLimits) {
            this(trace, outDir, width, scale, fps, codec, showGhosts, verifyFrames, clip, tailFrames,
                    nativeSpriteLimits, false);
        }

        public static Args parse(String[] argv) {
            SonicConfigurationService config = GameServices.configuration();
            String trace = null;
            String outDir = config.getString(SonicConfiguration.CAPTURE_OUTPUT_DIR);
            int width = SCREEN_WIDTH;
            String diagnosticRoot = System.getProperty("openggf.test.diagnostics");
            if (diagnosticRoot != null && !diagnosticRoot.isBlank()
                    && "target/trace-videos".equals(outDir)) {
                outDir = Path.of(diagnosticRoot, "trace-videos").toString();
            }
            int scale = config.getInt(SonicConfiguration.CAPTURE_SCALE);
            int fps = config.getInt(SonicConfiguration.CAPTURE_FPS);
            String codec = config.getString(SonicConfiguration.CAPTURE_CODEC);
            boolean showGhosts = config.getBoolean(SonicConfiguration.TRACE_SHOW_DESYNC_GHOSTS);
            int[] verifyFrames = null;
            String clip = null;
            int tailFrames = 150;
            boolean nativeSpriteLimits = true;
            Path movie = null;
            boolean showGameHud = config.getBoolean(SonicConfiguration.TRACE_SHOW_GAME_HUD);
            boolean noMusic = false;
            boolean skipLagFrames = false;

            for (int i = 0; i < argv.length; i++) {
                String arg = argv[i];
                switch (arg) {
                    case "--trace" -> trace = CliArguments.requireValue(argv, ++i, arg);
                    case "--out-dir" -> outDir = CliArguments.requireValue(argv, ++i, arg);
                    case "--width" -> width = CliArguments.parseInt(
                            CliArguments.requireValue(argv, ++i, arg));
                    case "--scale" -> scale = CliArguments.parseInt(CliArguments.requireValue(argv, ++i, arg));
                    case "--fps" -> fps = CliArguments.parseInt(CliArguments.requireValue(argv, ++i, arg));
                    case "--codec" -> codec = CliArguments.requireValue(argv, ++i, arg);
                    case "--no-ghosts" -> showGhosts = false;
                    case "--ghosts" -> showGhosts = true;
                    case "--no-sprite-limits" -> nativeSpriteLimits = false;
                    case "--no-hud" -> showGameHud = false;
                    case "--no-music" -> noMusic = true;
                    case "--verify" -> verifyFrames = parseFrameList(CliArguments.requireValue(argv, ++i, arg));
                    case "--clip" -> clip = CliArguments.requireValue(argv, ++i, arg);
                    case "--skip-lag-frames" -> skipLagFrames = true;
                    case "--tail-frames" -> tailFrames = CliArguments.parseInt(CliArguments.requireValue(argv, ++i, arg));
                    case "--movie" -> movie = Path.of(CliArguments.requireValue(argv, ++i, arg));
                    default -> throw new IllegalArgumentException("Unknown argument: " + arg);
                }
            }
            if (trace == null || trace.isBlank()) {
                throw new IllegalArgumentException("--trace <id|name|dir> is required");
            }
            if (skipLagFrames && (clip == null || !clip.startsWith("frames:"))) {
                throw new IllegalArgumentException(
                        "--skip-lag-frames needs --clip frames:START:END: only a frame window"
                                + " films the original's lag frames");
            }
            TraceCaptureDimensions.validateLogicalWidth(width);
            return new Args(trace, Path.of(outDir), width, scale, fps, codec, showGhosts,
                    verifyFrames, clip, tailFrames, nativeSpriteLimits, movie, showGameHud, noMusic,
                    skipLagFrames);
        }

        private static int[] parseFrameList(String spec) {
            String[] parts = spec.split(",");
            int[] frames = new int[parts.length];
            for (int i = 0; i < parts.length; i++) {
                frames[i] = Integer.parseInt(parts[i].trim());
            }
            return frames;
        }

    }

    static TraceCaptureDimensions captureDimensions(Args args) {
        return TraceCaptureDimensions.resolve(args.width(), args.scale());
    }

    static String captureSetupSummary(TraceEntry entry, Args args,
            TraceCaptureDimensions dimensions, boolean verifyOnly) {
        return (verifyOnly ? "VERIFY setup: " : "Capture setup: ")
                + "logical=" + dimensions.logicalWidth() + "x" + dimensions.logicalHeight()
                + " physical=" + dimensions.physicalWidth() + "x" + dimensions.physicalHeight()
                + " scale=" + dimensions.scale()
                + " width-mode=" + dimensions.widthMode()
                + " support-tier=" + dimensions.supportTier()
                + " trace=" + entry.dir()
                + " clip=" + (args.clip() == null ? "none" : args.clip())
                + " comparison=native_320x224"
                + (args.noMusic() ? " audio=sfx-only" : "")
                + (args.skipLagFrames() ? " lag-frames=skipped" : "")
                + (verifyOnly ? " (no video output)" : "");
    }

    /**
     * The music volume a capture runs at: full, or silent for {@code --no-music}. Never the
     * player's saved volume, and the sound-effect volume stays full either way, so
     * {@code --no-music} leaves the run's sound effects alone on the audio track.
     */
    static int capturedMusicVolume(Args args) {
        return args.noMusic() ? 0 : 100;
    }

    private static void printCaptureSetup(TraceEntry entry, Args args,
            TraceCaptureDimensions dimensions, boolean verifyOnly) {
        System.out.println(captureSetupSummary(entry, args, dimensions, verifyOnly));
    }

    static TraceReplayDrive.DriveOutcome driveSemanticFastForwardRow(
            TraceData trace, RecordingFrameDriver frameDriver,
            TraceReplayBootstrap.ReplayStartState replayStart,
            TraceExecutionPhase phase, int traceIndex) {
        return TraceReplayDrive.driveOneFrame(
                trace, frameDriver, replayStart, phase, traceIndex);
    }

    static boolean isFireTransitionClipStart(
            Sonic3kAIZEvents events, boolean previousFireActive) {
        return !previousFireActive && events != null && events.isFireTransitionActive();
    }

    static boolean isFireTransitionClipStop(Sonic3kAIZEvents events) {
        return events != null && events.isPostFireHazeActive();
    }

    static boolean shouldPresentOuterFrame(TraceReplayDrive.DriveOutcome outcome,
            TraceExecutionPhase phase) {
        return outcome.consumedRow()
                && (phase == TraceExecutionPhase.FULL_LEVEL_FRAME
                || phase == TraceExecutionPhase.FULL_LEVEL_FRAME_WITH_SIDEKICK_ANIMATION_HELD);
    }

    static boolean shouldPresentFrameWindowRow(TraceReplayDrive.DriveOutcome outcome,
            TraceExecutionPhase phase, TraceFrame previous, TraceFrame current) {
        if (!outcome.consumedRow() || phase == TraceExecutionPhase.ADVANCE_ONLY) return false;
        if (previous != null && previous.vblankCounter() >= 0 && current.vblankCounter() >= 0) {
            // A held gameplay counter still presents the title, fade or lag
            // VBlank. A cursor-only/no-VBlank row contributes no video/audio.
            return current.vblankCounter() != previous.vblankCounter();
        }
        return shouldPresentOuterFrame(outcome, phase);
    }

    static void requireCapturedFrames(long captured) {
        if (captured <= 0) {
            throw new IllegalStateException(
                    "capture produced zero rendered frames; refusing final mux");
        }
    }

    static Path publishCaptureManifest(Path output, TraceEntry entry,
            TraceMetadata trace, TraceCaptureDimensions dimensions,
            String clip, int tailFrames) throws java.io.IOException {
        return publishCaptureManifest(output, entry, trace, dimensions, clip, tailFrames,
                TraceCaptureLagFrames.KEEP);
    }

    static Path publishCaptureManifest(Path output, TraceEntry entry,
            TraceMetadata trace, TraceCaptureDimensions dimensions,
            String clip, int tailFrames, TraceCaptureLagFrames lagFrames)
            throws java.io.IOException {
        if (!Files.isRegularFile(output) || Files.size(output) <= 0) {
            throw new java.io.IOException("capture output is missing or empty: " + output);
        }
        return TraceCaptureManifest.write(output, entry, trace,
                dimensions, clip, clip != null && clip.startsWith("frames:") ? 0 : tailFrames,
                lagFrames);
    }

    public static void main(String[] argv) {
        // CLI composition root: wire process-wide services before any config is
        // read (Args.parse below), mirroring how Engine bootstraps EngineServices.
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        Args args = Args.parse(argv);
        TraceCaptureTool tool = new TraceCaptureTool();
        HeadlessGameBoot boot = null;
        try {
            boot = tool.run(args);
        } catch (Exception e) {
            System.err.println("Trace capture failed: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        } finally {
            if (boot != null) {
                boot.close();
            }
        }
    }

    /**
     * Resolves the trace, boots a headless session, replays + captures every
     * frame, and finalizes the MKV. Returns the boot so {@code main} can tear
     * it down in {@code finally}.
     */
    HeadlessGameBoot run(Args args) throws Exception {
        TraceCaptureDimensions dimensions = captureDimensions(args);
        disableExternalContentForDeterminism();
        // Apply the desync-ghost toggle so the shared LevelRenderer gate
        // (TraceRenderVisibility) honors it during capture. A trace-faithful
        // capture has no desync, so ghosts are off by default.
        GameServices.configuration().setConfigValue(
                SonicConfiguration.TRACE_SHOW_DESYNC_GHOSTS, args.showGhosts());
        // Evidence records at full level whatever volumes the player saved.
        GameServices.configuration().setSessionOverride(
                SonicConfiguration.AUDIO_MUSIC_VOLUME, capturedMusicVolume(args));
        GameServices.configuration().setSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME, 100);
        // --no-hud: the same frames without the game HUD (the shared HUD and object-drawn HUDs obey this
        // switch), so an editor can lift the HUD as the pixels that differ from a pass with it.
        GameServices.configuration().setConfigValue(
                SonicConfiguration.TRACE_SHOW_GAME_HUD, args.showGameHud());

        // --- resolve trace -------------------------------------------------
        TraceEntry entry;
        try {
            entry = resolveTrace(args.trace());
        } catch (UnmatchedTrace unmatched) {
            HostedTraceCapture hosted = resolveHostedStage(args, unmatched.catalog, unmatched.entries);
            if (hosted == null) {
                throw unmatched;
            }
            hosted.run(args, dimensions);
            return null;
        }
        if (GameId.SCD.code().equals(entry.gameId())) {
            HostedTraceCapture.resolve(entry.dir(), entry.bk2Path(), args.movie()).run(args, dimensions);
            return null;
        }
        printCaptureSetup(entry, args, dimensions, args.verifyFrames() != null);
        System.out.println("Capturing trace: " + entry.dir()
                + " (" + entry.gameId() + " zone=" + entry.zone() + " act=" + entry.act() + ")");

        TraceData trace = TraceData.load(entry.dir());
        TraceMetadata meta = trace.metadata();
        Bk2Movie movie = new Bk2MovieLoader().load(entry.bk2Path());

        TraceCapturePresentationSetup.CallerState callerPresentation =
                TraceCapturePresentationSetup.snapshot(GameServices.configuration());

        // --- pre-load configuration (must run BEFORE loadZoneAndAct) -------
        // Mirrors AbstractTraceReplayTest step 3: recorded team, cross-game
        // off, S3K intro-skip off for fresh-level traces. HeadlessGameBoot
        // loads the level AND registers the team, so this must precede boot().
        TraceReplaySessionBootstrap.prepareConfiguration(trace, meta);

        Path romPath = TraceToolRomLocations.resolve(
                entry.gameId(), GameServices.configuration(), Path.of(""));
        TraceCapturePresentationSetup presentation = TraceCapturePresentationSetup.open(
                GameServices.configuration(), dimensions, callerPresentation, GameServices.audio(), args.fps());
        if (!args.nativeSpriteLimits()) {
            presentation.disableNativeSpriteLimits();
        }
        // --- boot headless gameplay session -------------------------------
        try (CaptureBootScope<HeadlessGameBoot> scope = CaptureBootScope.open(
                presentation,
                () -> new HeadlessGameBoot(
                        dimensions.physicalWidth(), dimensions.physicalHeight(),
                        dimensions.logicalWidth(), dimensions.logicalHeight(),
                        SCREEN_WIDTH, SCREEN_HEIGHT))) {
            HeadlessGameBoot boot = scope.boot();
            boot.useOriginalRecordingForNextBoot();
            boot.setEntryProvenance(TraceReplayBootstrap.entryProvenanceForTraceReplay(trace));
            GameLoop loop = boot.boot(
                    romPath,
                    entry.zone(),
                    entry.act(),
                    trace.hardwareTimingSchedule().hasRecordedInput()
                            ? HardwareReadinessAdmissionPolicy.RECORDED
                            : HardwareReadinessAdmissionPolicy.LIVE);
        // This recording starts after the host's initial presentation. Reach
        // the same production omitted-presentation boundary as live replay
        // and the benchmark before installing recorded readiness ownership.
        GameServices.level().skipPendingInitialTitleCardPresentation();
        GameServices.level().consumeInLevelTitleCardRequest();
        // --- deterministic trace replay bootstrap -------------------------
        // Mirror AbstractTraceReplayTest steps 4-5: start position + ground
        // snap, then the shared replay bootstrap (timing prelude, native
        // frame-0 state, replay cursor). Build the recording driver over the
        // already-spawned player sprite and wire the BK2 movie + start frame.
        RecordingFrameDriver frameDriver =
                new RecordingFrameDriver(GameServices.camera().getFocusedSprite(), () -> loop);
        TraceReplayDrive.DriverFixture fixture = new TraceReplayDrive.DriverFixture(frameDriver);
        frameDriver.setBk2Movie(movie,
                TraceReplayBootstrap.recordingStartFrameForTraceReplay(trace));

        // Mirror HeadlessTestFixture.Builder.build steps 7-12: re-anchor
        // sidekicks, wire GroundSensor, re-run camera + level-event init,
        // re-apply S3K zone player state, refresh sidekick CPU bounds, and
        // ground-snap. The fixture runs these unconditionally at build time;
        // HeadlessGameBoot.boot only does loadZoneAndAct, so without these the
        // replay starts from default-load-derived bounds and drifts physics by
        // the first collision (e.g. AIZ x diverges ~400px by trace 2800). For
        // pre-level-intro-prefix traces applyStartPositionAndGroundSnap below
        // is a no-op, so this is the only place these run.
        boolean preparedNativeEntry =
                TraceReplaySessionBootstrap.prepareNativeS2TitleEntry(trace, fixture) != null;
        TraceReplaySessionBootstrap.BootstrapResult bootResult;
        if (preparedNativeEntry) {
            bootResult = TraceReplaySessionBootstrap.applyPreparedLevelBootstrap(trace, fixture, false);
        } else {
            TraceReplaySessionBootstrap.applyPostLoadLevelInit(trace);
            TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
            // Bonus-stage entry uses the loaded level and its reset camera.
            TraceReplaySessionBootstrap.applyBonusStageEntry(trace);
            bootResult = TraceReplaySessionBootstrap.applyBootstrap(trace, fixture, -1);
        }
        TraceReplayBootstrap.ReplayStartState replayStart = bootResult.replayStart();

        int startIndex = replayStart.startingTraceIndex();
        TraceFrame previousDriveFrame = replayStart.hasSeededTraceState()
                ? trace.getFrame(replayStart.seededTraceIndex())
                : startIndex > 0 ? trace.getFrame(startIndex - 1) : null;
        TraceReplaySessionBootstrap.alignFrameCountersForReplayStart(
                trace, replayStart, previousDriveFrame,
                startIndex < trace.frameCount() ? trace.getFrame(startIndex) : null);

        if (args.verifyFrames() != null) {
            runVerify(trace, meta, frameDriver, replayStart, args.verifyFrames());
            int maxRequested = java.util.Arrays.stream(args.verifyFrames()).max().orElse(-1);
            if (maxRequested >= trace.getFrame(trace.frameCount() - 1).frame()) {
                fixture.closeHardwareTimingReplayRun();
            }
            return scope.transferAfterRestoration();
        }

        // --- capture pipeline ---------------------------------------------
        String timestamp = ZonedDateTime.now(ZoneOffset.UTC).format(UTC_STAMP);
        String label = entry.dir().getFileName().toString();
        FfmpegEncoder encoder = new FfmpegEncoder(resolveFfmpeg(), 1);
        // --codec / capture.codec was parsed and then never reached the
        // encoder, so selecting one silently did nothing.
        SonicConfigurationService captureConfig = GameServices.configuration();
        encoder.setCodecs(args.codec(),
                captureConfig.getString(SonicConfiguration.CAPTURE_AUDIO_CODEC),
                captureConfig.getInt(SonicConfiguration.CAPTURE_ENCODER_THREADS),
                captureConfig.getString(SonicConfiguration.CAPTURE_ENCODER_PRESET));
        encoder.setCommandOverrides(
                captureConfig.getString(SonicConfiguration.CAPTURE_FFMPEG_PASS1_ARGS),
                captureConfig.getString(SonicConfiguration.CAPTURE_FFMPEG_PASS2_ARGS));
        CaptureRecorder recorder = new CaptureRecorder(
                encoder, BackpressurePolicy.BLOCK, /* queueCapacity */ 8,
                args.outDir(), label, timestamp,
                captureConfig.getString(SonicConfiguration.CAPTURE_CONTAINER));

        GlReadPixelsGrabber grabber = new GlReadPixelsGrabber(
                dimensions.physicalWidth(), dimensions.physicalHeight());
        // The offline lease is a non-consuming view of the already-authoritative
        // presentation producer, so both its rate and the container's rate are
        // the producer's rates. Take it before the recorder opens so the first
        // presented packet is observable.
        int sampleRate = GameServices.audio().outputSampleRate();
        int frameRate = GameServices.audio().presentationFrameRate();
        if (frameRate != args.fps()) {
            System.out.println("capture: requested " + args.fps()
                    + " fps but the presentation producer is clocked at "
                    + frameRate + " fps; capturing at " + frameRate
                    + " so audio and video stay in sync");
        }
        // The manager-owned recording lease follows producer rebuilds during
        // fresh level loads. The compatibility offline lease ends on reset.
        var audioLease = GameServices.audio().beginLiveCaptureAudio(frameRate);
        AudioFrameTap audioTap = audioLease::drainPresentationFrame;
        try {
            recorder.start(dimensions.physicalWidth(), dimensions.physicalHeight(),
                    frameRate, sampleRate);
        } catch (Throwable failedToOpen) {
            // The recorder never opened, so nothing will stop it and run the
            // finally below: release the lease here or it is leaked onto the
            // producer for the rest of the process.
            audioLease.close();
            throw failedToOpen;
        }
        HeadlessOuterAudioFrames audioFrames =
                new HeadlessOuterAudioFrames(audioTap);

        TraceCaptureLagFrames lagFrames = args.skipLagFrames()
                ? TraceCaptureLagFrames.skipLagFrames()
                : TraceCaptureLagFrames.KEEP;
        long captured = 0;
        boolean captureSucceeded = false;
        try (TraceCaptureStateWriter state = new TraceCaptureStateWriter(args.outDir())) {
            captured = args.clip() != null
                    ? driveClip(trace, frameDriver, replayStart, grabber, audioFrames,
                            recorder, args.clip(), args.tailFrames(), dimensions, fixture, state,
                            lagFrames)
                    : driveAndCapture(trace, meta, frameDriver, replayStart,
                            loop, grabber, audioFrames, recorder, dimensions, state);
            requireCapturedFrames(captured);
            if (args.clip() == null) {
                fixture.closeHardwareTimingReplayRun();
            }
            captureSucceeded = true;
        } finally {
            if (args.clip() != null) {
                // A clip ends before the trace does. Detach the timing
                // observer before session teardown without inventing
                // completions for rows beyond the certified semantic window.
                fixture.abortHardwareTimingReplayRun();
            }
            try {
                if (captureSucceeded) {
                    Path out = recorder.stop();
                    System.out.println("Captured " + captured + " frames -> " + out.toAbsolutePath());
                    Path manifest = publishCaptureManifest(
                            out, entry, meta, dimensions, args.clip(), args.tailFrames(),
                            lagFrames);
                    System.out.println("Output size: " + Files.size(out) + " bytes");
                    System.out.println("Capture manifest: " + manifest.toAbsolutePath());
                } else {
                    recorder.abort();
                }
            } finally {
                try {
                    audioLease.close();
                } finally {
                    // The grabber holds a frame-sized native read buffer for
                    // its lifetime now that it reuses one per grab.
                    grabber.close();
                }
            }
        }
        return scope.transferAfterRestoration();
        }
    }

    /**
     * Keeps ownership of a boot from the instant it is constructed until a
     * successful run returns it to {@link #main(String[])}. This closes both
     * the replay session and native boot if any post-construction step throws.
     */
    static final class BootOwnership<T extends AutoCloseable>
            implements AutoCloseable {
        private final T boot;
        private boolean transferred;

        BootOwnership(T boot) {
            this.boot = java.util.Objects.requireNonNull(boot, "boot");
        }

        T transfer() {
            transferred = true;
            return boot;
        }

        @Override
        public void close() throws Exception {
            if (transferred) {
                return;
            }
            try {
                boot.close();
            } catch (Exception failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("capture teardown failed", failure);
            }
        }
    }

    @FunctionalInterface
    interface CheckedBootFactory<T extends AutoCloseable> {
        T create() throws Exception;
    }

    /** Restores capture presentation before allowing boot ownership to escape. */
    static final class CaptureBootScope<T extends AutoCloseable>
            implements AutoCloseable {
        private final BootOwnership<T> ownership;
        private final AutoCloseable restoration;
        private boolean restorationAttempted;

        CaptureBootScope(T boot, AutoCloseable restoration) {
            this.ownership = new BootOwnership<>(boot);
            this.restoration = java.util.Objects.requireNonNull(
                    restoration, "restoration");
        }

        static <T extends AutoCloseable> CaptureBootScope<T> open(
                AutoCloseable restoration, CheckedBootFactory<T> factory)
                throws Exception {
            try {
                return new CaptureBootScope<>(factory.create(), restoration);
            } catch (Throwable failure) {
                try {
                    restoration.close();
                } catch (Throwable cleanup) {
                    failure.addSuppressed(cleanup);
                }
                if (failure instanceof Error error) throw error;
                if (failure instanceof Exception exception) throw exception;
                throw new IllegalStateException("capture boot construction failed", failure);
            }
        }

        T boot() {
            return ownership.boot;
        }

        T transferAfterRestoration() throws Exception {
            restorationAttempted = true;
            restoration.close();
            return ownership.transfer();
        }

        @Override
        public void close() throws Exception {
            Throwable failure = null;
            if (!restorationAttempted) {
                restorationAttempted = true;
                try {
                    restoration.close();
                } catch (Throwable cleanup) {
                    failure = cleanup;
                }
            }
            try {
                ownership.close();
            } catch (Throwable cleanup) {
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
            if (failure instanceof Error error) throw error;
            if (failure instanceof Exception exception) throw exception;
            if (failure != null) {
                throw new IllegalStateException("capture scope teardown failed", failure);
            }
        }
    }

    /**
     * Owns the headless capture loop's audio cadence: exactly one final-PCM
     * presentation and exactly one drain of that packet per outer framebuffer
     * frame the driver treats as presented.
     *
     * <p>Simulation-only fast-forward steps must not touch this object — they
     * may enqueue audio commands, but presenting per simulation step would
     * multiply the audio cadence by the number of steps. Conversely every
     * presented frame must be drained exactly once (captured during the window,
     * discarded outside it) so no stale packet is carried into the clip.
     *
     * <p>That contract is enforced here rather than merely documented: present
     * and drain must strictly alternate. Wiring a present into a per-simulation
     * -step body (the cadence-multiplying regression) therefore fails loudly on
     * the first fast-forward frame that runs more than one simulation step,
     * instead of silently emitting several packets per captured frame.
     */
    static final class HeadlessOuterAudioFrames {
        private final AudioFrameTap audioTap;
        private final short[] discardBuffer = new short[16384];
        private boolean presentedUndrained;
        private int presentedFrames;
        private int drainedFrames;

        HeadlessOuterAudioFrames(AudioFrameTap audioTap) {
            this.audioTap = audioTap;
        }

        /** Presents this outer frame's packet. Call once per presented frame. */
        void presentOuterFrame() {
            if (presentedUndrained) {
                throw new IllegalStateException(
                        "the previously presented packet has not been drained:"
                                + " exactly one presentation and one drain"
                                + " belong to each presented outer frame");
            }
            HeadlessGameBoot.presentHeadlessOuterAudioFrame();
            presentedUndrained = true;
            presentedFrames++;
        }

        /** Drains the presented packet into the recorder's PCM buffer. */
        int drainCaptured(short[] target) {
            beginDrain();
            return audioTap.drain(target);
        }

        /** Drains and discards the presented packet during fast-forward. */
        int discardPresented() {
            beginDrain();
            return audioTap.drain(discardBuffer);
        }

        private void beginDrain() {
            if (!presentedUndrained) {
                throw new IllegalStateException(
                        "no presented packet to drain: each drain must follow"
                                + " exactly one presentOuterFrame()");
            }
            presentedUndrained = false;
            drainedFrames++;
        }

        /** Test observation point: presented outer frames so far. */
        int presentedFrames() {
            return presentedFrames;
        }

        /** Test observation point: drained (captured or discarded) packets. */
        int drainedFrames() {
            return drainedFrames;
        }
    }

    static void disableExternalContentForDeterminism() {
        ModSubsystem.disableCurrentSessionForDeterminism();
    }

    /**
     * Drives the S3K phase loop (mirroring AbstractTraceReplayTest.replayS3kTrace)
     * and captures every gameplay-comparison frame. Returns the captured frame
     * count.
     */
    private long driveAndCapture(TraceData trace, TraceMetadata meta,
                                 RecordingFrameDriver frameDriver,
                                 TraceReplayBootstrap.ReplayStartState replayStart,
                                 GameLoop loop,
                                 GlReadPixelsGrabber grabber,
                                 HeadlessOuterAudioFrames audioFrames,
                                 CaptureRecorder recorder,
                                 TraceCaptureDimensions dimensions,
                                 TraceCaptureStateWriter state) throws Exception {
        short[] pcmBuffer = new short[16384];
        long frameIndex = 0;

        int driveTraceIndex = replayStart.startingTraceIndex();
        TraceFrame previousDriveFrame = replayStart.hasSeededTraceState()
                ? trace.getFrame(replayStart.seededTraceIndex())
                : driveTraceIndex > 0 ? trace.getFrame(driveTraceIndex - 1) : null;

        while (driveTraceIndex < trace.frameCount()) {
            TraceFrame driveFrame = trace.getFrame(driveTraceIndex);
            TraceExecutionPhase phase =
                    TraceReplayBootstrap.phaseForReplay(trace, previousDriveFrame, driveFrame);

            TraceReplayDrive.DriveOutcome outcome =
                    TraceReplayDrive.driveOneFrame(trace, frameDriver, replayStart, phase, driveTraceIndex);
            if (!outcome.consumedRow()) {
                continue;
            }

            if (shouldPresentOuterFrame(outcome, phase)) {
                audioFrames.presentOuterFrame();
                TraceReplayDrive.renderFrame(dimensions.logicalWidth());
                byte[] rgba = grabber.grab();
                int sampleCount = audioFrames.drainCaptured(pcmBuffer);
                state.row(frameIndex, driveTraceIndex);
                recorder.submit(new CapturedFrame(rgba, dimensions.physicalWidth(),
                        dimensions.physicalHeight(),
                        pcmBuffer, sampleCount, frameIndex++));
            }

            driveTraceIndex++;
            previousDriveFrame = driveFrame;
        }
        return frameIndex;
    }

    /**
     * Clip capture: fast-forwards (drives the trace without rendering/recording)
     * until the clip's start event, records only the window, and stops a tail
     * after the clip's stop event. Supports {@code aiz-battleship-to-boss}: start
     * recording when the AIZ2 battleship auto-scroll activates
     * ({@link com.openggf.game.sonic3k.events.Sonic3kAIZEvents#isBattleshipAutoScrollActive()}),
     * stop when the engine issues the AIZ2 end-boss music fade
     * ({@code AizEndBossInstance} → {@link com.openggf.audio.AudioManager#fadeOutMusic()}),
     * then record {@code tailFrames} more so the fade is visible/audible. Returns
     * the captured (submitted) frame count.
     */
    private long driveClip(TraceData trace, RecordingFrameDriver frameDriver,
                           TraceReplayBootstrap.ReplayStartState replayStart,
                           GlReadPixelsGrabber grabber,
                           HeadlessOuterAudioFrames audioFrames,
                           CaptureRecorder recorder, String clipName, int tailFrames,
                           TraceCaptureDimensions dimensions,
                           TraceReplayDrive.DriverFixture fixture,
                           TraceCaptureStateWriter state,
                           TraceCaptureLagFrames lagFrames)
            throws Exception {
        int[] frameWindow = parseFrameWindow(clipName);
        if (frameWindow != null && frameWindow[1] >= trace.frameCount()) {
            throw new IllegalArgumentException("clip end exceeds the trace row count");
        }
        boolean fireTransitionClip = "aiz-fire-transition".equals(clipName);
        boolean battleshipClip = "aiz-battleship-to-boss".equals(clipName);
        if (frameWindow == null && !fireTransitionClip && !battleshipClip) {
            throw new IllegalArgumentException("Unknown --clip '" + clipName
                    + "' (supported: frames:START:END, aiz-fire-transition, aiz-battleship-to-boss)");
        }
        // The aiz1_to_hcz trace transitions AIZ1 -> AIZ2 mid-run, and the act load
        // recreates the Sonic3kAIZEvents instance (Sonic3kLevelEventManager:189), so
        // the live handler must be re-resolved each frame (never cached). The
        // battleship (and its auto-scroll flag) live on the AIZ2 instance.
        if (frameWindow == null && resolveAizEvents() == null) {
            throw new IllegalStateException(
                    "--clip " + clipName + " requires a live S3K AIZ event state");
        }

        short[] pcmBuffer = new short[16384];
        long frameIndex = 0;          // captured (submitted) frame count
        boolean capturing = false;
        boolean previousFireActive = false;
        boolean fireTransitionStartPending = false;
        long fadeBaseline = -1;
        long stopAtFrame = -1;        // captured-frame index at which to stop (after tail)

        int driveTraceIndex = replayStart.startingTraceIndex();
        TraceFrame previousDriveFrame = replayStart.hasSeededTraceState()
                ? trace.getFrame(replayStart.seededTraceIndex())
                : driveTraceIndex > 0 ? trace.getFrame(driveTraceIndex - 1) : null;

        System.out.println("clip " + clipName + ": fast-forwarding to semantic start...");
        while (driveTraceIndex < trace.frameCount()
                && (frameWindow == null || driveTraceIndex <= frameWindow[1])) {
            TraceFrame driveFrame = trace.getFrame(driveTraceIndex);
            TraceExecutionPhase phase =
                    TraceReplayBootstrap.phaseForReplay(trace, previousDriveFrame, driveFrame);
            TraceReplayDrive.DriveOutcome outcome =
                    driveSemanticFastForwardRow(trace, frameDriver, replayStart, phase,
                            driveTraceIndex);
            if (!outcome.consumedRow()) {
                continue;
            }

            if (!capturing) {
                Sonic3kAIZEvents live = resolveAizEvents();
                if (fireTransitionClip) {
                    fireTransitionStartPending = fireTransitionStartPending
                            || isFireTransitionClipStart(live, previousFireActive);
                }
            }

            boolean presentRow = frameWindow == null
                    ? shouldPresentOuterFrame(outcome, phase)
                    : shouldPresentFrameWindowRow(outcome, phase, previousDriveFrame, driveFrame);
            if (presentRow && frameWindow != null
                    && lagFrames.skips(phase, trace, driveTraceIndex)) {
                // The row is driven like any other; it only goes unfilmed. No
                // picture and no audio packet belong to it, before the window
                // as inside it, so the sound stays on the pictures it is cut to.
                presentRow = false;
                if (driveTraceIndex >= frameWindow[0]) {
                    lagFrames.skipped(driveTraceIndex);
                }
            }
            if (presentRow) {
                if (!capturing) {
                    Sonic3kAIZEvents live = resolveAizEvents();
                    boolean start = frameWindow != null ? driveTraceIndex >= frameWindow[0]
                            : fireTransitionClip
                            ? fireTransitionStartPending
                                    || isFireTransitionClipStart(live, previousFireActive)
                            : live != null && live.isBattleshipAutoScrollActive();
                    if (start) {
                        capturing = true;
                        fadeBaseline = GameServices.audio().musicFadeOutCount();
                        fireTransitionStartPending = false;
                        System.out.println("clip: semantic start -> capture begins");
                    }
                }
                // Exactly one presentation per outer frame the clip treats as
                // presented, whether or not the capture window is open.
                audioFrames.presentOuterFrame();
                if (capturing) {
                    TraceReplayDrive.renderFrame(dimensions.logicalWidth());
                    byte[] rgba = grabber.grab();
                    int sampleCount = audioFrames.drainCaptured(pcmBuffer);
                    state.row(frameIndex, driveTraceIndex);
                    recorder.submit(new CapturedFrame(rgba, dimensions.physicalWidth(),
                            dimensions.physicalHeight(),
                            pcmBuffer, sampleCount, frameIndex++));
                    lagFrames.filmed(driveTraceIndex);
                    boolean stop = frameWindow != null ? driveTraceIndex >= frameWindow[1]
                            : fireTransitionClip
                            ? isFireTransitionClipStop(resolveAizEvents())
                            : GameServices.audio().musicFadeOutCount() > fadeBaseline;
                    if (stopAtFrame < 0 && stop) {
                        stopAtFrame = frameIndex + (frameWindow == null ? tailFrames : 0);
                        System.out.println("clip: semantic stop -> recording " + (frameWindow == null ? tailFrames : 0)
                                + " more frame(s)");
                    }
                    if (stopAtFrame >= 0 && frameIndex >= stopAtFrame) {
                        break;
                    }
                } else {
                    // Fast-forward: the packet was presented above, so drain and
                    // discard it. Leaving it undrained would carry a stale
                    // packet into the first captured frame of the clip.
                    audioFrames.discardPresented();
                }
            }

            Sonic3kAIZEvents live = resolveAizEvents();
            previousFireActive = live != null && live.isFireTransitionActive();
            driveTraceIndex++;
            previousDriveFrame = driveFrame;
        }
        if (!capturing) {
            System.out.println("clip: WARNING semantic start never detected; nothing captured");
        } else if (frameWindow == null && stopAtFrame < 0) {
            System.out.println("clip: WARNING semantic stop never detected; captured to end of "
                    + "trace (" + frameIndex + " frames)");
        }
        if (lagFrames.skipping()) {
            System.out.println("clip: left out " + lagFrames.skippedRows().size()
                    + " lag frame(s) at trace rows " + lagFrames.skippedRows());
            System.out.println("clip: output frame -> trace row: "
                    + lagFrames.describeFrameRows());
        }
        return frameIndex;
    }

    /** Inclusive zero-based trace row window; it selects output, never replay state. */
    static int[] parseFrameWindow(String clip) {
        if (!clip.startsWith("frames:")) return null;
        String[] fields = clip.split(":", -1);
        if (fields.length != 3) {
            throw new IllegalArgumentException("frame clip syntax is frames:START:END");
        }
        int start = Integer.parseInt(fields[1]);
        int end = Integer.parseInt(fields[2]);
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("frame clip requires 0 <= START <= END");
        }
        return new int[]{start, end};
    }

    private Sonic3kAIZEvents resolveAizEvents() {
        if (GameServices.module().getLevelEventProvider()
                instanceof Sonic3kLevelEventManager s3kEvents) {
            return s3kEvents.getAizEvents();
        }
        return null;
    }

    /**
     * Headless self-verify: drive the trace to the requested frames and print
     * rings + camera_x. No GL capture. Confirms trace-faithfulness (e.g. AIZ
     * rings=97 / camera_x=0x443C at trace frame 16507).
     */
    private void runVerify(TraceData trace, TraceMetadata meta,
                           RecordingFrameDriver frameDriver,
                           TraceReplayBootstrap.ReplayStartState replayStart,
                           int[] verifyFrames) {
        int maxFrame = 0;
        for (int f : verifyFrames) {
            maxFrame = Math.max(maxFrame, f);
        }
        java.util.Set<Integer> wanted = new java.util.HashSet<>();
        for (int f : verifyFrames) {
            wanted.add(f);
        }

        int driveTraceIndex = replayStart.startingTraceIndex();
        TraceFrame previousDriveFrame = replayStart.hasSeededTraceState()
                ? trace.getFrame(replayStart.seededTraceIndex())
                : driveTraceIndex > 0 ? trace.getFrame(driveTraceIndex - 1) : null;

        System.out.println("=== VERIFY trajectory (rings, camera_x at requested frames) ===");
        while (driveTraceIndex < trace.frameCount() && driveTraceIndex <= maxFrame) {
            TraceFrame driveFrame = trace.getFrame(driveTraceIndex);
            TraceExecutionPhase phase =
                    TraceReplayBootstrap.phaseForReplay(trace, previousDriveFrame, driveFrame);
            TraceReplayDrive.DriveOutcome outcome =
                    TraceReplayDrive.driveOneFrame(trace, frameDriver, replayStart, phase, driveTraceIndex);
            if (!outcome.consumedRow()) {
                continue;
            }

            if (wanted.contains(driveFrame.frame())) {
                var sprite = GameServices.camera().getFocusedSprite();
                int rings = sprite.getRingCount();
                int camX = GameServices.camera().getX() & 0xFFFF;
                System.out.printf(
                        "VERIFY frame=%d rings=%d (0x%02X) camera_x=0x%04X x=%d y=%d phase=%s%n",
                        driveFrame.frame(), rings, rings, camX,
                        sprite.getCentreX(), sprite.getCentreY(), phase);
            }
            driveTraceIndex++;
            previousDriveFrame = driveFrame;
        }
        System.out.println("=== VERIFY complete ===");
    }

    /** Resolves the shared catalog for capture and for the cartridge benchmark. */
    static TraceEntry resolveTrace(String spec) {
        Path catalog = Path.of(GameServices.configuration().getString(SonicConfiguration.TRACE_CATALOG_DIR));
        List<TraceEntry> entries = TraceCatalog.scan(catalog);
        TraceEntry entry = findTrace(spec, entries);
        if (entry == null) {
            throw new UnmatchedTrace(spec, catalog, entries);
        }
        // Run capture can dispatch here once shared continuous replay is available.
        return requireCapturable(entry);
    }

    private static final class UnmatchedTrace extends IllegalArgumentException {
        private final Path catalog;
        private final List<TraceEntry> entries;

        private UnmatchedTrace(String spec, Path catalog, List<TraceEntry> entries) {
            super("No trace matched '" + spec + "' (catalog " + catalog + " has " + entries.size() + " entries)");
            this.catalog = catalog;
            this.entries = entries;
        }
    }

    /** Resolve the shared catalog first so cartridge names and indices retain their meaning. */
    private static TraceEntry findTrace(String spec, List<TraceEntry> entries) {
        int index = catalogIndex(spec);
        if (index >= 0 && index < entries.size()) {
            return entries.get(index);
        }
        for (TraceEntry entry : entries) {
            if (entry.dir().getFileName().toString().equalsIgnoreCase(spec)) {
                return entry;
            }
        }

        Path asPath = Path.of(spec);
        Path absolute = asPath.toAbsolutePath().normalize();
        for (TraceEntry entry : TraceCatalog.scan(asPath.getParent() == null ? asPath : asPath.getParent())) {
            if (entry.dir().toAbsolutePath().normalize().equals(absolute)) {
                return entry;
            }
        }
        return null;
    }

    private static HostedTraceCapture resolveHostedStage(Args args, Path catalog, List<TraceEntry> entries)
            throws java.io.IOException {
        Path literal = Path.of(args.trace()).toAbsolutePath().normalize();
        HostedTraceCapture direct = HostedTraceCapture.resolve(literal, null, args.movie());
        if (direct != null) {
            return direct;
        }

        // CD stage discovery is also being added to the shared catalog. Until
        // then, append these directories to preserve existing cartridge indices.
        Path cdCatalog = catalog.resolve(GameId.SCD.code());
        if (!Files.isDirectory(cdCatalog)) {
            return null;
        }
        var known = entries.stream().map(e -> e.dir().toAbsolutePath().normalize())
                .collect(Collectors.toSet());
        List<Path> stages;
        try (var children = Files.list(cdCatalog)) {
            stages = children.filter(Files::isDirectory)
                    .filter(dir -> !known.contains(dir.toAbsolutePath().normalize()))
                    .filter(dir -> Files.isRegularFile(dir.resolve("metadata.json")))
                    .filter(dir -> TraceFiles.resolve(dir, "physics.csv") != null)
                    .sorted(Comparator.comparing(dir -> dir.getFileName().toString()))
                    .toList();
        }
        int index = catalogIndex(args.trace());
        if (index >= entries.size() && index - entries.size() < stages.size()) {
            return HostedTraceCapture.resolve(stages.get(index - entries.size()), null, args.movie());
        }
        for (Path stage : stages) {
            if (stage.getFileName().toString().equalsIgnoreCase(args.trace())) {
                return HostedTraceCapture.resolve(stage, null, args.movie());
            }
        }
        return null;
    }

    private static int catalogIndex(String spec) {
        try {
            return Integer.parseInt(spec.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /**
     * Rejects a multi-segment trace run, which cannot be captured by this
     * single-scene pipeline; returns any ordinary trace entry unchanged.
     */
    static TraceEntry requireCapturable(TraceEntry entry) {
        if (entry.isRun()) {
            throw new IllegalArgumentException(
                    "Trace run '" + entry.dir().getFileName() + "' is a multi-segment run and is "
                    + "not capturable; capture its segments individually (each segment directory "
                    + "under the run is an ordinary trace).");
        }
        return entry;
    }

    private static String resolveFfmpeg() {
        return FfmpegEncoder.findFfmpeg()
                .map(Path::toString)
                .orElse("ffmpeg");
    }
}
