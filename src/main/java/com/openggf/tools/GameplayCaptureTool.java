package com.openggf.tools;

import com.openggf.serialization.EngineMappers;
import com.openggf.game.GameMode;

import com.openggf.capture.FfmpegEncoder;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameId;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePaths;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.PictureSelection;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Pictures or films any section of gameplay: boots a zone/act on the production
 * path, optionally teleports the leader, drives it with a BizHawk input log (an
 * authored {@code Input Log.txt} from {@link InputLogAuthorTool} or a recorded
 * {@code .bk2}), and writes PNG frames, a per-frame state CSV, and an MP4 when
 * {@code ffmpeg} is on {@code PATH}.
 *
 * <p>The state CSV is the agent-facing product: it names the frame where the
 * interesting thing happened so only that PNG needs viewing. Originating task:
 * FBZ2 {@code $1DC0} squeeze capture, 2026-09-13.
 *
 * <pre>
 * mvn exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" \
 *   "-Dexec.args=--game s3k --zone fbz --act 2 --x 0x1CF0 --y 0x76C \
 *     --input target/capture/squeeze.txt --out-dir target/capture/squeeze"
 * </pre>
 */
public final class GameplayCaptureTool {

    private GameplayCaptureTool() {
    }

    public static void main(String[] args) throws Exception {
        Arguments arguments = Arguments.parse(args);
        Report report = run(arguments);
        System.out.println(report.summary());
    }

    public static Report run(Arguments arguments) throws IOException {
        Bk2Movie movie = arguments.input() == null ? null
                : new Bk2MovieLoader().loadMovieOrInputLog(arguments.input());
        int scriptFrames = movie == null ? 0 : Math.max(0, movie.getFrameCount() - arguments.inputStart());
        int totalFrames = arguments.frames() != null ? arguments.frames() : arguments.settle() + scriptFrames;
        if (totalFrames <= 0) {
            throw new IllegalArgumentException("Nothing to capture: supply --input or --frames");
        }
        if (arguments.interactivePacing() && movie != null) {
            int usedFrames = Math.min(scriptFrames, Math.max(0, totalFrames - arguments.settle()));
            for (int i = 0; i < usedFrames; i++)
                MutatorGameplayCaptureTool.PresentationInput.validate(movie.getFrame(i + arguments.inputStart()));
        }
        Path outDir = arguments.outDir();
        Path framesDir = outDir.resolve("frames");
        Files.createDirectories(framesDir);
        // A game hosted from other media (Sonic CD's disc) names its stages and opens its media
        // through its module; every other game boots from its cartridge ROM as before.
        com.openggf.game.GameModule hostedModule = HostedTraceCapture.hostedModule(arguments.game());
        com.openggf.game.internal.HostedGameMedia hostedMedia = hostedModule == null ? null
                : com.openggf.game.internal.HostedGameMedia.of(hostedModule);
        if (hostedMedia != null && (arguments.rom() != null || arguments.nativePcm())) {
            throw new IllegalArgumentException(arguments.game() + " is hosted from its media: --rom and --native-pcm do not apply");
        }
        Path romPath = hostedMedia != null ? null : arguments.rom() != null ? arguments.rom()
                : TraceToolRomLocations.resolve(arguments.game(), GameServices.configuration(), Path.of(""));
        Path donorMedia = "off".equals(arguments.donor()) ? null : arguments.donorRom();
        if (!"off".equals(arguments.donor()) && donorMedia == null
                && GameModuleRegistry.mediaKind(GameId.fromCode(arguments.donor()))
                == GameModuleRegistry.MediaKind.CARTRIDGE_ROM) {
            donorMedia = TraceToolRomLocations.resolve(arguments.donor(), GameServices.configuration(), Path.of(""));
        }
        GameplayCaptureSession.Settings settings = new GameplayCaptureSession.Settings(
                arguments.width(), arguments.mainCharacter(), arguments.sidekickCharacter(),
                arguments.donor(), donorMedia, arguments.startX(), arguments.startY(), arguments.emeralds(), arguments.titleCard(),
                arguments.completeSpecialStage(), arguments.vIntRunCount(), arguments.cameraXSub(),
                arguments.starPost(), arguments.rings(), arguments.reverseGravity(), arguments.endOfLevel(),
                arguments.drawMode(), arguments.dormantStyle());
        com.openggf.game.internal.HostedGameMedia.Level hostedLevel = hostedMedia == null ? null
                : hostedMedia.levelNamed(arguments.zone(), arguments.act() + 1);
        int zone = hostedLevel != null ? hostedLevel.zone() : ZoneIds.resolve(arguments.game(), arguments.zone());
        int act = hostedLevel != null ? hostedLevel.act() : arguments.act();
        com.openggf.game.GameDataSource hostedSource = hostedMedia == null ? null : hostedMedia.openConfiguredMedia();

        List<Path> pngs = new ArrayList<>();
        int deathFrame = -1;
        int lastFrame = -1;
        String stopReason = "frame budget reached";
        NativePcmCapture nativePcm = null;
        // --no-hud: the same frames without the game HUD (debug.traceRender.showGameHud, which the shared HUD and
        // object-drawn HUDs obey), so an editor can lift the HUD as the pixels that differ from a pass with it.
        if (arguments.noHud()) {
            // In memory, as TraceCaptureTool sets its switches: the session clears session overrides when it opens.
            GameServices.configuration().setConfigValue(
                    com.openggf.configuration.SonicConfiguration.TRACE_SHOW_GAME_HUD, false);
        }
        boolean pacedBlend = arguments.interactivePacing() && arguments.interpolation();
        try (GameplayCaptureSession session = new GameplayCaptureSession(settings);
             BufferedWriter state = Files.newBufferedWriter(outDir.resolve("state.csv"), StandardCharsets.UTF_8);
             // One row per written picture; state.csv keeps its one-row-per-logic-frame schema.
             BufferedWriter pictures = arguments.picturesPerFrame() == 1 && !pacedBlend ? null
                     : Files.newBufferedWriter(outDir.resolve("pictures.csv"), StandardCharsets.UTF_8)) {
            if (pictures != null) pictures.write("picture,frame,phase,alpha,outcome,file\n");
            if (arguments.mod() != null) session.applyMod(arguments.mod());
            if (!arguments.mutators().isEmpty()) session.requestMutators(arguments.mutators());
            if (!arguments.teamSwitches().isEmpty())
                GameServices.configuration().setSessionOverride(
                        com.openggf.configuration.SonicConfiguration.HEROES_MODE, true);
            if (arguments.extraTeams() != null)
                GameServices.configuration().setSessionOverride(
                        com.openggf.configuration.SonicConfiguration.DATA_SELECT_EXTRA_PLAYER_COMBOS, arguments.extraTeams());
            if (arguments.saveSlots() != null) seedSaveSlots(arguments.saveSlots(), arguments.game());
            if (arguments.titleScreen()) session.startAtTitle();
            if (arguments.rewindPlan().active()) session.enableLiveRewind(arguments.rewindPlan());
            if (arguments.interpolation()) session.enableInterpolation();
            if (arguments.audio()) session.enableAudio();
            if (arguments.noMusic()) session.silenceMusic();
            if (arguments.nativePcm()) {
                // The stage taps the accurate (Nuked) chip's pins; this diagnostic capture selects that
                // production core explicitly for its own session instead of failing inside level load.
                GameServices.configuration().setSessionOverride(com.openggf.configuration.SonicConfiguration.AUDIO_FM_CORE,
                        com.openggf.audio.synth.FmCoreSelection.ACCURATE.configValue());
                com.openggf.audio.AudioNativePcmCaptureAccess.enable(GameServices.audio(), NativePcmCapture.configFromBk2(arguments.input(),
                        romPath, GameServices.configuration().getString(com.openggf.configuration.SonicConfiguration.REGION)));
                // Observe from before boot: the session's driver initialisation (the policy's boot program) is
                // written when the presentation session is installed, which can happen during boot.
                nativePcm = new NativePcmCapture(outDir, GameServices.audio());
            }
            if (hostedSource != null) session.boot(hostedSource, hostedModule, zone, act, settings);
            else session.boot(romPath, zone, act, settings);
            boolean verifyAfterTitleStart = arguments.titleScreen() && !arguments.mutators().isEmpty();
            if (!verifyAfterTitleStart && !arguments.mutators().isEmpty()) session.verifyRequestedMutators();
            if (arguments.timerFrames() != null) session.declareTimer(arguments.timerFrames());
            if (nativePcm != null) nativePcm.endBoot();
            var audio = GameServices.audio();
            int sampleRate = arguments.audio() ? audio.outputSampleRate() : 0;
            if (arguments.audio() && audio.presentationFrameRate()!=arguments.fps())
                throw new IllegalArgumentException("Audio presentation rate differs from capture fps");
            // The manager-owned handle carries its lease through ordinary title/level producer rebuilds.
            try (var presentationInput = arguments.interactivePacing()
                        ? MutatorGameplayCaptureTool.PresentationInput.install(session.loop()) : null;
                 var capture = arguments.audio() ? audio.beginLiveCaptureAudio(arguments.fps()) : null;
                 var pcm = arguments.audio()
                         ? new BufferedOutputStream(Files.newOutputStream(outDir.resolve("audio.pcm")))
                         : java.io.OutputStream.nullOutputStream()) {
                if (capture!=null && (capture.frameRate()!=arguments.fps() || capture.sampleRate()!=sampleRate))
                    throw new IllegalArgumentException("Audio clock differs from capture settings");
                short[] samples = capture==null ? new short[0] : new short[capture.maxStereoFramesPerPacket()*2];
                state.write(arguments.titleScreen() ? GameplayCaptureSession.stateHeaderWithHostState() : GameplayCaptureSession.stateHeader());
                state.newLine();
                for (int frame = 0; frame < totalFrames; frame++) {
                    int scriptIndex = frame - arguments.settle();
                    int movieIndex = scriptIndex + arguments.inputStart();
                    Bk2FrameInput input = movie != null && scriptIndex >= 0 && scriptIndex < scriptFrames
                            ? movie.getFrame(movieIndex) : null;
                    if (arguments.rewindPlan().active()) session.holdLiveRewind(arguments.rewindPlan().heldAt(frame));
                    var heroes = arguments.teamSwitches().isEmpty() ? null
                            : com.openggf.game.session.SessionManager.getCurrentGameplayMode().getHeroesMode();
                    var outcomeBefore = heroes == null ? null : heroes.lastOutcome();
                    Integer teamSwitch = arguments.teamSwitches().get(frame);
                    if (teamSwitch != null) heroes.requestSwitch(teamSwitch);
                    if (presentationInput == null) session.step(input);
                    else session.stepPresentation(input, presentationInput);
                    if (verifyAfterTitleStart && session.loop().getCurrentGameMode() == GameMode.LEVEL) {
                        session.verifyRequestedMutators();
                        verifyAfterTitleStart = false;
                    }
                    if (arguments.audio()) {
                        if (presentationInput == null) session.loop().presentOuterFrame(false, false);
                        else com.openggf.Engine.presentOuterAudioFrame(session.loop(), false, false);
                        int count=capture.drainPresentationFrame(samples)*2;
                        for(int i=0;i<count;i++) { pcm.write(samples[i]&255); pcm.write((samples[i]>>>8)&255); }
                        if (nativePcm != null) nativePcm.endFrame(frame);
                    }
                    if (heroes != null && heroes.lastOutcome() != outcomeBefore
                            && heroes.lastOutcome().kind() != com.openggf.game.session.HeroesModeRuntime.OutcomeKind.WAITING) {
                        var outcome = heroes.lastOutcome();
                        System.out.println("Heroes switch at frame " + frame + ": " + outcome.kind() + " "
                                + outcome.oldLeader().getCode() + " -> "
                                + (outcome.newLeader() != null ? outcome.newLeader().getCode() : outcome.refusal())
                                + (outcome.cameraCut() ? " (camera cut)" : ""));
                    }
                    lastFrame = frame;
                    state.write(arguments.titleScreen() ? session.stateLineWithHostState(frame, input) : session.stateLine(frame, input));
                    state.newLine();
                    boolean wanted = frame >= arguments.captureFrom()
                            && ((frame - arguments.captureFrom()) % arguments.every() == 0
                            || arguments.stills().contains(frame));
                    if (wanted) {
                        if (arguments.picturesPerFrame() == 1) {
                            PictureSelection selection = pacedBlend ? session.presentationPicture() : PictureSelection.LATEST;
                            RgbaImage image = pacedBlend ? session.render(selection) : session.render();
                            Path png = framesDir.resolve(String.format(Locale.ROOT, "%05d.png", frame));
                            ScreenshotCapture.saveFramePNG(image, png);
                            if (pacedBlend) {
                                String alpha = selection instanceof PictureSelection.Between between
                                        ? Double.toString(between.alpha()) : "";
                                writePictureRow(pictures, pngs.size(), frame, 0, alpha, session.lastMotionOutcome(), png);
                            }
                            pngs.add(png);
                        } else {
                            writePhasedPictures(session, arguments, frame, framesDir, pngs, pictures);
                        }
                        if (arguments.stills().contains(frame)) {
                            // As before, a still of a phased frame shows the last picture.
                            Path still = outDir.resolve(String.format(Locale.ROOT, "still-%05d.png", frame));
                            Files.copy(pngs.getLast(), still, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        }
                    }
                    if (session.player().getDead()) {
                        if (deathFrame < 0) {
                            deathFrame = frame;
                        }
                        if (arguments.stopOnDeath() && frame >= deathFrame + arguments.deathGrace()) {
                            stopReason = "leader died at frame " + deathFrame;
                            break;
                        }
                    }
                }
            }
            if (verifyAfterTitleStart) session.verifyRequestedMutators();
            if (arguments.audio()) {
                Path raw=outDir.resolve("audio.pcm");
                var format=new javax.sound.sampled.AudioFormat(sampleRate,16,2,true,false);
                try(var input=new javax.sound.sampled.AudioInputStream(Files.newInputStream(raw),format,Files.size(raw)/4)) {
                    javax.sound.sampled.AudioSystem.write(input,javax.sound.sampled.AudioFileFormat.Type.WAVE,outDir.resolve("audio.wav").toFile());
                }
                Files.delete(raw);
            }
        } finally {
            if (hostedSource instanceof AutoCloseable media) {
                try {
                    media.close();
                } catch (Exception closing) {
                    throw new IOException("closing " + arguments.game() + " media", closing);
                }
            }
            if (nativePcm != null) nativePcm.close();
            // The opt-in only applies to this capture's presentation sessions, even when boot fails.
            if (arguments.nativePcm()) com.openggf.audio.AudioNativePcmCaptureAccess.enable(GameServices.audio(), null);
        }
        Path video = null;
        String videoNote = "video skipped (--no-video)";
        if (arguments.video()) {
            Optional<Path> ffmpeg = FfmpegEncoder.findFfmpeg();
            if (ffmpeg.isEmpty()) {
                videoNote = "video skipped (ffmpeg not on PATH)";
            } else if (pngs.size() < 2) {
                videoNote = "video skipped (fewer than two frames captured)";
            } else {
                video = encodeVideo(ffmpeg.get(), pngs, outDir.resolve("capture.mp4"), arguments);
                videoNote = video == null ? "video failed (see ffmpeg output above)" : "video " + video;
            }
        }
        return new Report(outDir, pngs.size(), lastFrame + 1, deathFrame, stopReason, video, videoNote,
                outDir.resolve("state.csv"));
    }

    /** Largest {@code --pictures-per-frame}: 16 pictures per 60 Hz logic frame is a 960 fps recording. */
    static final int MAX_PICTURES_PER_FRAME = 16;

    /**
     * The capture's synthetic picture clock: picture {@code phase} of {@code picturesPerFrame} is drawn
     * {@code phase / picturesPerFrame} of a logic frame after the newest service, the phase
     * {@code LiveFrameRuntime} measures on host time for a window picture. No wall clock is read, so a
     * capture repeats exactly. As in live play the view trails the newest logic frame: phase 0 shows the
     * previous frame's positions and the last phase stops one picture short of the newest.
     */
    static PictureSelection picturePhase(int phase, int picturesPerFrame) {
        if (phase < 0 || phase >= picturesPerFrame) throw new IllegalArgumentException("phase outside the logic frame");
        return PictureSelection.between((double) phase / picturesPerFrame);
    }

    /**
     * Writes {@code --pictures-per-frame} pictures of the newest logic frame as
     * {@code frames/<frame>-<phase>.png} in phase order. With {@code --interpolation} each is the
     * production picture at its {@link #picturePhase}; without it the exact picture is drawn once and
     * repeated, so an interpolated and an exact capture share a picture rate.
     */
    private static void writePhasedPictures(GameplayCaptureSession session, Arguments arguments, int frame,
                                            Path framesDir, List<Path> pngs, BufferedWriter pictures) throws IOException {
        int count = arguments.picturesPerFrame();
        Path exact = null;
        for (int phase = 0; phase < count; phase++) {
            Path png = framesDir.resolve(String.format(Locale.ROOT, "%05d-%02d.png", frame, phase));
            String alpha = "", outcome = "EXACT";
            if (arguments.interpolation()) {
                PictureSelection selection = picturePhase(phase, count);
                ScreenshotCapture.saveFramePNG(session.render(selection), png);
                alpha = Double.toString(((PictureSelection.Between) selection).alpha());
                outcome = session.lastMotionOutcome();
            } else if (exact == null) {
                ScreenshotCapture.saveFramePNG(session.render(), png);
                exact = png;
            } else {
                Files.copy(exact, png, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            writePictureRow(pictures, pngs.size(), frame, phase, alpha, outcome, png);
            pngs.add(png);
        }
    }

    private static void writePictureRow(BufferedWriter pictures, int index, int frame, int phase,
                                        String alpha, String outcome, Path png) throws IOException {
        pictures.write(index + "," + frame + "," + phase + "," + alpha + "," + outcome + ","
                + png.getParent().getFileName() + "/" + png.getFileName() + "\n");
    }

    private static Path encodeVideo(Path ffmpeg, List<Path> pngs, Path out, Arguments arguments) throws IOException {
        int scale = Math.max(1, arguments.scale());
        // Phased pictures divide the logic frame evenly, so the video keeps real time at fps * N.
        String fps = Math.max(1, arguments.fps()) * arguments.picturesPerFrame() + "/" + Math.max(1, arguments.every());
        // Enumerate this invocation's frames. A directory glob also picks up
        // PNGs left by an earlier, longer capture into the same output root.
        Path sequence = Files.createTempFile(out.toAbsolutePath().getParent(), ".capture-video-", ".ffconcat");
        try {
            try (BufferedWriter list = Files.newBufferedWriter(sequence, StandardCharsets.UTF_8)) {
                list.write("ffconcat version 1.0\n");
                for (Path png : pngs) {
                    // These are invocation-owned frames/<number>.png names.
                    // Keep user-chosen parent names (which may contain line
                    // breaks) out of ffconcat's line-oriented entries.
                    String relativePng = sequence.getParent().relativize(png.toAbsolutePath())
                            .toString().replace(File.separatorChar, '/');
                    list.write("file '" + relativePng.replace("'", "'\\''") + "'\n");
                }
            }
            List<String> command = new ArrayList<>(List.of(
                    ffmpeg.toString(), "-y", "-loglevel", "error",
                    "-r", fps, "-f", "concat", "-safe", "0", "-i", sequence.toString(),
                    "-vf", "scale=iw*" + scale + ":ih*" + scale + ":flags=neighbor",
                    "-pix_fmt", "yuv420p", "-crf", "18", out.toString()));
            Process process = new ProcessBuilder(command).inheritIO().start();
            try {
                if (!process.waitFor(10, TimeUnit.MINUTES)) {
                    process.destroyForcibly();
                    return null;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                return null;
            }
            return process.exitValue() == 0 && Files.exists(out) ? out : null;
        } finally {
            Files.deleteIfExists(sequence);
        }
    }

    /** What was captured and where; {@code summary()} is the console report. */
    public record Report(Path outDir, int pngCount, int framesStepped, int deathFrame, String stopReason,
                         Path video, String videoNote, Path stateCsv) {
        public String summary() {
            return "Captured " + pngCount + " PNG frame(s) over " + framesStepped + " stepped frame(s) -> "
                    + outDir.toAbsolutePath() + "\n"
                    + "Stop: " + stopReason + (deathFrame >= 0 ? " (death frame " + deathFrame + ")" : "") + "\n"
                    + "State: " + stateCsv.toAbsolutePath() + "\n"
                    + videoNote;
        }
    }

    /**
     * Declared Data Select setup: writes each slot of {@code file} (a JSON object mapping slot
     * numbers to save payloads, the shape {@code S3kSaveSnapshotProvider} writes) through the
     * production {@link SaveManager}, so the files carry the real envelope and checksum. Only an
     * explicit {@code -Dopenggf.saveRoot} is accepted: the default root is the user's own saves.
     */
    static void seedSaveSlots(Path file, String game) throws IOException {
        String root = System.getProperty(SavePaths.ROOT_PROPERTY);
        if (root == null || root.isBlank())
            throw new IllegalArgumentException("--save-slots needs -D" + SavePaths.ROOT_PROPERTY
                    + "=<private directory>; it never writes the default save root");
        var mapper = EngineMappers.json();
        java.util.Map<String, java.util.Map<String, Object>> slots = mapper.readValue(file.toFile(),
                new com.fasterxml.jackson.core.type.TypeReference<>() { });
        SaveManager saves = new SaveManager(Path.of(root));
        for (var entry : slots.entrySet()) {
            int slot = Arguments.number(entry.getKey(), "--save-slots slot");
            if (slot < 1) throw new IllegalArgumentException("--save-slots slots are one-based: " + entry.getKey());
            saves.writeSlot(game, slot, entry.getValue());
        }
    }

    /** Parsed CLI. Numbers accept decimal or {@code 0x} hex. */
    public record Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                            String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                            int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                            boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                            Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                            Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                            Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                            boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                            Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic, boolean noHud,
                            String drawMode, String dormantStyle, int picturesPerFrame, boolean interpolation,
                            GameplayCaptureRewindPlan rewindPlan, List<String> mutators,
                            Map<Integer, Integer> teamSwitches) {

        /**
         * {@code rewindPlan} directs every live rewind hold; {@code rewindFrom}/{@code rewindFrames} name its first.
         * {@code mutators} are the requested {@code --mutator} launch settings. {@code teamSwitches} maps a capture
         * frame to a Heroes-mode switch press before it ({@code 1} forward, {@code -1} back).
         */
        public Arguments {
            if (rewindPlan == null) rewindPlan = GameplayCaptureRewindPlan.single(rewindFrom, rewindFrames);
            mutators = List.copyOf(mutators);
            teamSwitches = teamSwitches == null ? Map.of() : Map.copyOf(teamSwitches);
        }

        /** No Heroes-mode switch presses. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic, boolean noHud,
                         String drawMode, String dormantStyle, int picturesPerFrame, boolean interpolation,
                         GameplayCaptureRewindPlan rewindPlan, List<String> mutators) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, rewindFrom,
                    rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, noHud, drawMode, dormantStyle,
                    picturesPerFrame, interpolation, rewindPlan, mutators, Map.of());
        }

        /** The single normal-speed {@code --rewind} window, the configured budget and no requested mutators. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic, boolean noHud,
                         String drawMode, String dormantStyle, int picturesPerFrame, boolean interpolation) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, rewindFrom,
                    rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, noHud, drawMode, dormantStyle,
                    picturesPerFrame, interpolation, null, List.of());
        }

        /** One exact picture per logic frame: no phased pictures and no display interpolation. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic, boolean noHud,
                         String drawMode, String dormantStyle) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, rewindFrom,
                    rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, noHud, drawMode, dormantStyle, 1, false);
        }

        /** EDGE widescreen draw mode with greyscale dormant objects, the pinned capture defaults, and a HUD choice. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic, boolean noHud) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, rewindFrom,
                    rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, noHud, "EDGE", "NORMAL");
        }

        /** Without a HUD choice (the game HUD is drawn), with a widescreen draw mode and dormant style. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic,
                         String drawMode, String dormantStyle) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, rewindFrom,
                    rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, false, drawMode, dormantStyle);
        }

        /** The pinned capture defaults: EDGE, greyscale dormant objects and the game HUD drawn. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames, boolean noMusic) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, rewindFrom,
                    rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, false, "EDGE", "NORMAL");
        }

        /** With music in the audio capture. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams, Integer timerFrames) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel,
                    rewindFrom, rewindFrames, saveSlots, extraTeams, timerFrames, false);
        }

        /** Without a declared level timer. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames,
                         Path saveSlots, String extraTeams) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel,
                    rewindFrom, rewindFrames, saveSlots, extraTeams, null);
        }

        /** Without seeded Data Select saves or extra teams. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel, int rewindFrom, int rewindFrames) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel,
                    rewindFrom, rewindFrames, null, null);
        }

        /** Without a held-rewind window. */
        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm, boolean endOfLevel) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, endOfLevel, -1, 0);
        }

        /** True on frames inside a {@code --rewind} window, which holds the live rewind key. */
        public boolean rewindHeldAt(int frame) {
            return rewindPlan.heldAt(frame) != null;
        }

        public Arguments(String game, Path rom, String zone, int act, Integer startX, Integer startY, int width,
                         String mainCharacter, String sidekickCharacter, String donor, Path donorRom, Path input,
                         int settle, int inputStart, Integer frames, int captureFrom, int every, Set<Integer> stills,
                         boolean stopOnDeath, int deathGrace, boolean video, int scale, int fps,
                         Path outDir, String emeralds, boolean titleCard, boolean completeSpecialStage,
                         Integer vIntRunCount, Integer cameraXSub, boolean starPost, Integer rings, boolean reverseGravity,
                         Path mod, boolean titleScreen, boolean audio, boolean interactivePacing,
                         boolean nativePcm) {
            this(game, rom, zone, act, startX, startY, width, mainCharacter, sidekickCharacter, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, stills, stopOnDeath, deathGrace, video, scale, fps,
                    outDir, emeralds, titleCard, completeSpecialStage, vIntRunCount, cameraXSub, starPost, rings,
                    reverseGravity, mod, titleScreen, audio, interactivePacing, nativePcm, false);
        }

        public static Arguments parse(String[] argv) {
            String game = "s3k";
            Path rom = null;
            String zone = null;
            Integer act = null;
            Integer startX = null;
            boolean starPost = false;
            Integer startY = null;
            int width = 320;
            String main = "sonic";
            String sidekick = "";
            String donor = "off";
            Path donorRom = null;
            Path input = null;
            int settle = 0;
            int inputStart = 0;
            Integer frames = null;
            int captureFrom = 0;
            int every = 1;
            Set<Integer> stills = new LinkedHashSet<>();
            boolean stopOnDeath = true;
            int deathGrace = 60;
            boolean video = true;
            int scale = 3;
            int fps = 60;
            Path outDir = null;
            String emeralds = null;
            boolean reverseGravity = false;
            boolean endOfLevel = false;
            Integer vIntRunCount = null;
            Integer cameraXSub = null;
            Integer rings = null;
            Integer timerFrames = null;
            boolean titleCard = false;
            boolean noHud = false;
            boolean completeSpecialStage = false;
            Path mod = null;
            boolean titleScreen=false, audio=false, interactivePacing=false, nativePcm=false, noMusic=false;
            int rewindFrom = -1, rewindFrames = 0;
            List<GameplayCaptureRewindPlan.Window> rewindWindows = new ArrayList<>();
            String rewindScope = null, rewindSeconds = null;
            Boolean rewindRefill = null, rewindBonus = null, rewindSpecial = null;
            Path saveSlots = null;
            String extraTeams = null;
            String drawMode = "EDGE", dormantStyle = "NORMAL";
            int picturesPerFrame = 1;
            boolean interpolation = false;
            List<String> mutators = new ArrayList<>();
            Map<Integer, Integer> teamSwitches = new java.util.TreeMap<>();
            for (int i = 0; i < argv.length; i++) {
                String flag = argv[i];
                switch (flag) {
                    case "--game" -> game = value(argv, ++i, flag).toLowerCase(Locale.ROOT);
                    case "--rom" -> rom = Path.of(value(argv, ++i, flag));
                    case "--mod" -> mod = Path.of(value(argv, ++i, flag));
                    case "--title-screen" -> titleScreen=true;
                    case "--interactive-pacing" -> interactivePacing=true;
                    case "--audio" -> audio=true;
                    case "--no-music" -> noMusic=true;
                    case "--native-pcm" -> nativePcm=true;
                    case "--zone" -> zone = value(argv, ++i, flag);
                    case "--act" -> act = number(value(argv, ++i, flag), flag);
                    case "--x" -> startX = number(value(argv, ++i, flag), flag);
                    case "--y" -> startY = number(value(argv, ++i, flag), flag);
                    case "--width" -> width = number(value(argv, ++i, flag), flag);
                    case "--draw-mode" -> drawMode = choice(value(argv, ++i, flag), flag, "EDGE", "NATIVE");
                    case "--dormant-style" -> dormantStyle =
                            choice(value(argv, ++i, flag), flag, "GREYSCALE", "NORMAL", "HIDDEN");
                    case "--main" -> main = value(argv, ++i, flag);
                    case "--sidekick" -> {
                        String raw = value(argv, ++i, flag);
                        sidekick = raw.equalsIgnoreCase("none") ? "" : raw;
                    }
                    case "--donor" -> donor = value(argv, ++i, flag).toLowerCase(Locale.ROOT);
                    case "--donor-rom", "--donor-media" -> donorRom = Path.of(value(argv, ++i, flag));
                    case "--input" -> input = Path.of(value(argv, ++i, flag));
                    case "--settle" -> settle = number(value(argv, ++i, flag), flag);
                    case "--input-start" -> inputStart = number(value(argv, ++i, flag), flag);
                    case "--frames" -> frames = number(value(argv, ++i, flag), flag);
                    case "--capture-from" -> captureFrom = number(value(argv, ++i, flag), flag);
                    case "--every" -> every = number(value(argv, ++i, flag), flag);
                    case "--stills" -> {
                        for (String token : value(argv, ++i, flag).split(",")) {
                            if (!token.isBlank()) {
                                stills.add(number(token.trim(), flag));
                            }
                        }
                    }
                    case "--stop-on-death" -> stopOnDeath = Boolean.parseBoolean(value(argv, ++i, flag));
                    case "--death-grace" -> deathGrace = number(value(argv, ++i, flag), flag);
                    case "--no-video" -> video = false;
                    case "--scale" -> scale = number(value(argv, ++i, flag), flag);
                    case "--fps" -> fps = number(value(argv, ++i, flag), flag);
                    case "--pictures-per-frame" -> picturesPerFrame = number(value(argv, ++i, flag), flag);
                    case "--interpolation" -> interpolation = true;
                    case "--out-dir" -> outDir = Path.of(value(argv, ++i, flag));
                    case "--emeralds" -> emeralds = value(argv, ++i, flag);
                    case "--reverse-gravity" -> reverseGravity = true;
                    case "--end-of-level" -> endOfLevel = true;
                    case "--title-card" -> titleCard = true;
                    case "--no-hud" -> noHud = true;
                    case "--star-post" -> starPost = true;
                    case "--vint-run-count" -> vIntRunCount = number(value(argv, ++i, flag), flag);
                    case "--camera-x-sub" -> cameraXSub = number(value(argv, ++i, flag), flag);
                    case "--rings" -> rings = number(value(argv, ++i, flag), flag);
                    case "--mutator" -> mutators.add(value(argv, ++i, flag));
                    case "--switch" -> parseTeamSwitch(value(argv, ++i, flag), teamSwitches);
                    case "--timer" -> {
                        timerFrames = number(value(argv, ++i, flag), flag);
                        if (timerFrames < 0) throw new IllegalArgumentException("--timer needs a frame count of 0 or more");
                    }
                    case "--complete-special-stage" -> completeSpecialStage = true;
                    case "--save-slots" -> saveSlots = Path.of(value(argv, ++i, flag));
                    case "--extra-teams" -> extraTeams = value(argv, ++i, flag);
                    case "--rewind" -> rewindWindows.add(GameplayCaptureRewindPlan.parseWindow(value(argv, ++i, flag), flag));
                    case "--rewind-scope" -> rewindScope = GameplayCaptureRewindPlan.parseScope(value(argv, ++i, flag), flag);
                    case "--rewind-seconds" -> rewindSeconds = GameplayCaptureRewindPlan.parseSeconds(value(argv, ++i, flag), flag);
                    case "--rewind-refill-on-life-loss" ->
                            rewindRefill = GameplayCaptureRewindPlan.parseBoolean(value(argv, ++i, flag), flag);
                    case "--rewind-bonus-stages" ->
                            rewindBonus = GameplayCaptureRewindPlan.parseBoolean(value(argv, ++i, flag), flag);
                    case "--rewind-special-stages" ->
                            rewindSpecial = GameplayCaptureRewindPlan.parseBoolean(value(argv, ++i, flag), flag);
                    default -> throw new IllegalArgumentException("Unknown argument: " + flag);
                }
            }
            GameplayCaptureRewindPlan rewindPlan = new GameplayCaptureRewindPlan(rewindWindows, rewindScope,
                    rewindSeconds, rewindRefill, rewindBonus, rewindSpecial);
            if (!rewindPlan.windows().isEmpty()) {
                rewindFrom = rewindPlan.windows().getFirst().from();
                rewindFrames = rewindPlan.windows().getFirst().length();
            }
            if (zone == null || act == null) {
                throw new IllegalArgumentException("--zone and --act are required");
            }
            if (outDir == null) {
                throw new IllegalArgumentException("--out-dir is required");
            }
            if (every <= 0) {
                throw new IllegalArgumentException("--every must be positive");
            }
            if (act < 1) {
                throw new IllegalArgumentException("--act is one-based (1 or 2)");
            }
            if (titleScreen && (startX!=null || startY!=null || starPost || rings!=null || timerFrames!=null || emeralds!=null
                    || reverseGravity || endOfLevel || vIntRunCount!=null || cameraXSub!=null
                    || !isFirstLevel(game, zone, act)))
                throw new IllegalArgumentException("--title-screen starts before assembly: use first zone/act and no positioned setup");
            if (audio && (captureFrom!=0 || every!=1 || fps!=60)) throw new IllegalArgumentException("--audio requires capture-from 0, every 1, fps 60");
            if (noMusic && !audio) throw new IllegalArgumentException("--no-music requires --audio");
            if (nativePcm && (!audio || input == null || !input.toString().toLowerCase(Locale.ROOT).endsWith(".bk2")))
                throw new IllegalArgumentException("--native-pcm requires --audio and a .bk2 --input whose SyncSettings select the output");
            if (interactivePacing && (completeSpecialStage || fps != 60))
                throw new IllegalArgumentException("--interactive-pacing requires native 60 Hz presentation and no debug stage completion");
            if (rewindPlan.active() && interactivePacing)
                throw new IllegalArgumentException("--rewind holds the key between direct gameplay steps; it does not combine with --interactive-pacing");
            if ((saveSlots != null || extraTeams != null) && !titleScreen)
                throw new IllegalArgumentException("--save-slots and --extra-teams set up Data Select: use --title-screen");
            if (picturesPerFrame < 1 || picturesPerFrame > MAX_PICTURES_PER_FRAME)
                throw new IllegalArgumentException("--pictures-per-frame takes 1 to " + MAX_PICTURES_PER_FRAME);
            if (interpolation && !interactivePacing && picturesPerFrame < 2)
                throw new IllegalArgumentException("--interpolation draws pictures between logic frames: "
                        + "use --pictures-per-frame 2 or more");
            if (picturesPerFrame > 1 && interactivePacing)
                throw new IllegalArgumentException("--pictures-per-frame phases one canonical logic frame per input row; "
                        + "it does not combine with --interactive-pacing");
            if (interpolation && rewindPlan.active())
                throw new IllegalArgumentException("--interpolation does not combine with --rewind");
            if (!mutators.isEmpty()) {
                if (mod == null) throw new IllegalArgumentException("--mutator names a mutator of the --mod package: add --mod");
                // Syntax only; ids, options and values are checked against the loaded definitions at launch.
                com.openggf.mods.mutators.MutatorLaunchRequests.parse(mutators);
            }
            return new Arguments(game, rom, zone, act - 1, startX, startY, width, main, sidekick, donor, donorRom, input,
                    settle, inputStart, frames, captureFrom, every, Set.copyOf(stills), stopOnDeath, deathGrace,
                    video, scale, fps, outDir, emeralds, titleCard, completeSpecialStage,
                    vIntRunCount, cameraXSub, starPost, rings, reverseGravity, mod, titleScreen, audio, interactivePacing,
                    nativePcm, endOfLevel, rewindFrom, rewindFrames, saveSlots, extraTeams, timerFrames, noMusic, noHud,
                    drawMode, dormantStyle, picturesPerFrame, interpolation, rewindPlan, mutators, teamSwitches);
        }

        /** {@code --switch FRAME:fwd|back}: a Heroes-mode switch press before capture frame {@code FRAME}. */
        private static void parseTeamSwitch(String raw, Map<Integer, Integer> into) {
            int colon = raw.indexOf(':');
            if (colon < 0) throw new IllegalArgumentException("--switch takes FRAME:fwd or FRAME:back");
            int frame = number(raw.substring(0, colon).trim(), "--switch");
            String direction = raw.substring(colon + 1).trim().toLowerCase(Locale.ROOT);
            int press = switch (direction) {
                case "fwd", "forward" -> 1;
                case "back", "backward" -> -1;
                default -> throw new IllegalArgumentException("--switch direction must be fwd or back");
            };
            if (frame < 0 || into.putIfAbsent(frame, press) != null)
                throw new IllegalArgumentException("--switch frames must be distinct and non-negative");
        }

        private static String choice(String raw, String flag, String... allowed) {
            String value = raw.trim().toUpperCase(Locale.ROOT);
            for (String candidate : allowed) if (candidate.equals(value)) return value;
            throw new IllegalArgumentException(flag + " must be one of " + String.join(", ", allowed));
        }

        /** The game's first zone and act: a title-first capture names it, as the title starts there. */
        static boolean isFirstLevel(String game, String zone, int oneBasedAct) {
            var hosted = com.openggf.game.internal.HostedGameMedia.of(HostedTraceCapture.hostedModule(game));
            if (hosted != null) {
                return hosted.levelNamed(zone, oneBasedAct).equals(new com.openggf.game.internal.HostedGameMedia.Level(0, 0));
            }
            return ZoneIds.resolve(game, zone) == 0 && oneBasedAct == 1;
        }

        private static String value(String[] argv, int index, String flag) {
            return CliArguments.requireValue(argv, index, flag);
        }

        static int number(String raw, String flag) {
            String text = raw.trim().toLowerCase(Locale.ROOT);
            try {
                if (text.startsWith("0x")) {
                    return Integer.parseInt(text.substring(2), 16);
                }
                if (text.startsWith("$")) {
                    return Integer.parseInt(text.substring(1), 16);
                }
                return Integer.parseInt(text);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid number for " + flag + ": " + raw);
            }
        }
    }

    /** Zone ids by number or by the constant names of the per-game id classes. */
    static final class ZoneIds {
        private ZoneIds() {
        }

        static int resolve(String game, String zone) {
            String text = zone.trim();
            if (text.matches("(?i)(0x|\\$)?[0-9a-f]+") && (text.matches("\\d+") || text.matches("(?i)(0x|\\$).*"))) {
                return Arguments.number(text, "--zone");
            }
            String className = switch (game) {
                case "s3k" -> "com.openggf.game.sonic3k.constants.Sonic3kZoneIds";
                case "s1" -> "com.openggf.game.sonic1.constants.Sonic1Constants";
                case "s2" -> "com.openggf.game.sonic2.Sonic2LevelEventManager";
                default -> throw new IllegalArgumentException("Unknown game: " + game);
            };
            String constant = "ZONE_" + text.toUpperCase(Locale.ROOT);
            if (game.equals("s1")) {
                // The boot indexes Sonic1ZoneRegistry's play order (GHZ, MZ, SYZ, LZ, SLZ, SBZ),
                // not the ROM zone ids in Sonic1Constants (GHZ, LZ, MZ, SLZ, SYZ, SBZ).
                int index = java.util.List.of("GHZ", "MZ", "SYZ", "LZ", "SLZ", "SBZ")
                        .indexOf(text.toUpperCase(Locale.ROOT));
                if (index >= 0) return index;
            }
            try {
                return Class.forName(className).getField(constant).getInt(null);
            } catch (ReflectiveOperationException e) {
                throw new IllegalArgumentException("Unknown zone '" + zone + "' for " + game
                        + " (use a number or a name such as fbz)");
            }
        }
    }
}
