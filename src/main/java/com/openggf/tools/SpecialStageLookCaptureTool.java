package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.audio.LiveCaptureAudioHandle;
import com.openggf.capture.FfmpegEncoder;
import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.configuration.ConfigCatalog;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageEntryPresentationController;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.internal.SpecialStageDisplays;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.special.CdSpecialStageProvider;
import com.openggf.game.soniccd.special.CdSpecialStageSession;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.mods.code.DevelopmentPatchLoader;
import com.openggf.trace.TraceMetadata;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.locks.LockSupport;
import java.util.function.ToIntFunction;

import static com.openggf.platform.gl.GL.GL_SCISSOR_TEST;
import static com.openggf.platform.gl.GL.glDisable;
import static com.openggf.platform.gl.GL.glEnable;
import static com.openggf.platform.gl.GL.glScissor;
import static com.openggf.platform.gl.GL.GL_COLOR_BUFFER_BIT;
import static com.openggf.platform.gl.GL.GL_DEPTH_BUFFER_BIT;
import static com.openggf.platform.gl.GL.GL_RENDERER;
import static com.openggf.platform.gl.GL.glClear;
import static com.openggf.platform.gl.GL.glClearColor;
import static com.openggf.platform.gl.GL.glFinish;
import static com.openggf.platform.gl.GL.glGetError;
import static com.openggf.platform.gl.GL.glGetString;
import static org.lwjgl.opengl.GL15.GL_QUERY_RESULT;
import static org.lwjgl.opengl.GL15.glBeginQuery;
import static org.lwjgl.opengl.GL15.glEndQuery;
import static org.lwjgl.opengl.GL15.glGenQueries;
import static org.lwjgl.opengl.GL33.GL_TIME_ELAPSED;
import static org.lwjgl.opengl.GL33.glGetQueryObjecti64;

/**
 * Films a special stage from one run. For Blue Spheres and Sonic CD, Original alone compares
 * the console's picture with the wider one. With a 3D display the left picture is the wide Original.
 *
 * <pre>
 * --recording DIR   an S2, S3K or Sonic CD special stage recording with metadata.json
 * --scd-stage N     instead of a recording, film CD stage 1-8 (disc demos on 1 and 6, pilot elsewhere)
 * --out DIR         where to write (required)
 * --display NAME    display name. Defaults to 3D_HIGH in Sonic 2, ORIGINAL elsewhere. Repeat for --swap
 * --view VIEW       both (default), display, or difference
 * --size WxH        each picture; default 1280x720
 * --rows A-B        film these rows only; default the whole stage. 60 rows are one second
 * --stills A,B,C    also save these rows as PNG
 * --fps N           output pictures per second (60 by default), independent of the 60 Hz stage clock
 * --slow N          film N times slower and keep the 3D displays moving on every picture
 * --swap N          switch every N rows, as a player would: between several displays, or one and the original
 * --audio           include the game's sound
 * --no-music        leave the music out of it
 * --no-sfx          leave the sound effects out of it
 * --crf N           x264 quality, lower is better; default 16
 * --no-video        stills and measurements only
 * --states          write a checksum of the whole stage after every row to states.csv
 * --draw-mode MODE  edge (default) or native
 * --hud-edge        put the counters at the edges, as the player's HUD setting can
 * --team CODES      play it as someone else, such as knuckles or tails,sonic. The run goes its own way then
 * --mod JAR         with a mod, whose characters --team can name, such as mica-and-talon:mica
 * --japanese        with Japanese graphics, where Tails is called Miles
 * --timings         report processor and graphics time. With --swap --no-video --view display at 60 Hz,
 *                   pace the switches in real time and report each switch's slowest picture
 * </pre>
 */
public final class SpecialStageLookCaptureTool {
    private static final int FPS = 60;
    /** Rows drawn before the first wanted one, so the smoothing is already in motion. */
    private static final int WARM_UP = 30;
    /** The fade to white after the emerald, during which the stage stands still. */
    private static final int EXIT_FADE = 24;

    private Path recording, out;
    private static final String ORIGINAL = "ORIGINAL";
    private final List<String> displays = new ArrayList<>();
    private String view = "both";
    private int width = 1280, height = 720;
    private int from = -1, to = Integer.MAX_VALUE, swap, slow = 1, fps = FPS, crf = 16;
    private final Set<Integer> stills = new TreeSet<>();
    private boolean audio, music = true, sfx = true, video = true, states, timings, hudAtEdge, japanese;
    private String team;
    private Path mod;

    private GameLoop loop;
    private GraphicsManager graphics;
    private SpecialStageProvider stage;
    private int logicalWidth;
    private boolean spheres, cd, loading;
    private Integer cdStage;
    private String drawMode = "EDGE";
    private final List<Long> processor = new ArrayList<>(), graphicsTime = new ArrayList<>(), switches = new ArrayList<>();
    private String requested;
    private boolean switching;
    private int query;

    public static void main(String[] args) throws Exception {
        filmCdDrive(args, null);
    }

    /** Also used by the test-side tour to film a short drive with the same switches and comparisons. */
    public static void filmCdDrive(String[] args, ToIntFunction<CdSpecialStageSession> driver) throws Exception {
        new SpecialStageLookCaptureTool().run(args, driver);
    }

    private void run(String[] args, ToIntFunction<CdSpecialStageSession> driver) throws Exception {
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--recording" -> recording = Path.of(args[++i]);
                case "--scd-stage" -> cdStage = Integer.valueOf(args[++i]);
                case "--out" -> out = Path.of(args[++i]);
                case "--display" -> displays.add(args[++i]);
                case "--view" -> view = args[++i];
                case "--size" -> {
                    String[] size = args[++i].split("x");
                    width = Integer.parseInt(size[0]);
                    height = Integer.parseInt(size[1]);
                }
                case "--rows" -> {
                    String[] rows = args[++i].split("-");
                    from = Integer.parseInt(rows[0]);
                    to = Integer.parseInt(rows[1]);
                }
                case "--stills" -> Arrays.stream(args[++i].split(",")).map(Integer::valueOf).forEach(stills::add);
                case "--fps" -> fps = Integer.parseInt(args[++i]);
                case "--slow" -> slow = Integer.parseInt(args[++i]);
                case "--swap" -> swap = Integer.parseInt(args[++i]);
                case "--crf" -> crf = Integer.parseInt(args[++i]);
                case "--audio" -> audio = true;
                case "--no-music" -> music = false;
                case "--no-sfx" -> sfx = false;
                case "--no-video" -> video = false;
                case "--states" -> states = true;
                case "--draw-mode" -> drawMode = args[++i].toUpperCase(Locale.ROOT);
                case "--hud-edge" -> hudAtEdge = true;
                case "--timings" -> timings = true;
                case "--team" -> team = args[++i];
                case "--mod" -> mod = Path.of(args[++i]);
                case "--japanese" -> japanese = true;
                default -> throw new IllegalArgumentException("Unknown option " + args[i]);
            }
        }
        if ((recording == null) == (cdStage == null) || out == null) {
            throw new IllegalArgumentException("Use --out and either --recording or --scd-stage");
        }
        if (cdStage != null && (cdStage < 1 || cdStage > 8)) throw new IllegalArgumentException("Use --scd-stage 1 to 8");
        if (driver != null && (cdStage == null || to == Integer.MAX_VALUE)) {
            throw new IllegalArgumentException("A drive needs --scd-stage and --rows");
        }
        String game = cdStage == null ? TraceMetadata.load(recording.resolve("metadata.json")).game() : "scd";
        spheres = "s3k".equals(game);
        cd = "scd".equals(game);
        if (!spheres && !cd && !"s2".equals(game)) throw new IllegalArgumentException("Expected an S2, S3K or CD recording");
        if (cd && (team != null || japanese || mod != null)) {
            throw new IllegalArgumentException("CD uses the character and graphics on the disc");
        }
        if (!Set.of("both", "display", "difference").contains(view)) {
            throw new IllegalArgumentException("Use --view both, display or difference");
        }
        if (!Set.of("EDGE", "NATIVE").contains(drawMode)) throw new IllegalArgumentException("Use --draw-mode edge or native");
        if (displays.isEmpty()) displays.add(spheres || cd ? ORIGINAL : "3D_HIGH");
        List<String> choices = ConfigCatalog.meta(cd ? SonicConfiguration.SCD_SPECIAL_STAGE_DISPLAY
                : spheres ? SonicConfiguration.S3K_SPECIAL_STAGE_DISPLAY
                : SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY).choices();
        if (!choices.containsAll(displays)) throw new IllegalArgumentException("The displays are " + choices);
        if (displays.size() > 1 && swap == 0) throw new IllegalArgumentException("Several displays need --swap");
        if (fps < FPS || slow < 1) throw new IllegalArgumentException("Use --fps 60 or more and --slow 1 or more");
        if (slow > 1 && audio) throw new IllegalArgumentException("A slowed film has no sound");
        Files.createDirectories(out);
        // The nearest supported screen shape decides what the original shows at the sides.
        double shape = 224.0 * width / height;
        WidescreenAspect aspect = Arrays.stream(WidescreenAspect.values())
                .min((a, b) -> Double.compare(Math.abs(a.pixelWidth() - shape), Math.abs(b.pixelWidth() - shape))).orElseThrow();
        logicalWidth = aspect.pixelWidth();
        List<String> players = cd ? List.of("sonic", "") : team == null ? SpecialStageRecording.team(recording)
                : List.of(team.split(",")[0], team.contains(",") ? team.substring(team.indexOf(',') + 1) : "");
        try (var disc = cd ? new CdHostedMedia().openConfiguredMedia(GameServices.configuration()) : null;
             var loaded = mod == null ? null : DevelopmentPatchLoader.openJar(mod);
             var resolver = new GameplayCaptureSession.DevelopmentResolverScope();
             HeadlessGameBoot boot = new HeadlessGameBoot(width, height, aspect.pixelWidth(), 224)) {
            configure(aspect, players);
            if (loaded != null) boot.setLaunchModuleDecorator((module, request) -> resolver.decorate(loaded, module, request));
            loop = cd ? boot.boot(disc, new SonicCdGameModule(), 0, 0)
                    : boot.boot(TraceToolRomLocations.resolve(game, GameServices.configuration(), Path.of("")), 0, 0);
            graphics = GameServices.graphics();
            graphics.setViewport(0, 0, width, height);
            // A standalone CD visit has no enclosing campaign to receive its exit.
            stage = cd ? new CdSpecialStageProvider(() -> disc) : GameServices.module().getSpecialStageProvider();
            try (var run = cdStage == null ? new SpecialStageRecording(recording, stage)
                    : new SpecialStageRecording(cdStage, (CdSpecialStageProvider) stage, driver)) {
                film(run);
            } finally {
                stage.reset();
                graphics.cleanup();
            }
        }
    }

    private void configure(WidescreenAspect aspect, List<String> players) {
        SonicConfigurationService config = GameServices.configuration();
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.setSessionOverride(SonicConfiguration.WIDESCREEN_DRAW_MODE, drawMode);
        config.setSessionOverride(SonicConfiguration.DISPLAY_HUD_ANCHOR, hudAtEdge ? "LEFT_EDGE" : "DEFAULT");
        config.setSessionOverride(SonicConfiguration.DISPLAY_WINDOW_AUTOSIZE, false);
        config.setSessionOverride(SonicConfiguration.SCREEN_WIDTH, aspect.pixelWidth());
        config.setSessionOverride(SonicConfiguration.SCREEN_HEIGHT, 224);
        config.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, players.get(0));
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, players.get(1));
        config.setSessionOverride(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS, japanese);
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, audio);
        config.setSessionOverride(SonicConfiguration.AUDIO_MUSIC_VOLUME, music ? 100 : 0);
        config.setSessionOverride(SonicConfiguration.AUDIO_SFX_VOLUME, sfx ? 100 : 0);
        config.resolveDisplayAspect();
    }

    private void film(SpecialStageRecording run) throws Exception {
        boolean pair = view.equals("both");
        int filmWidth = pair ? width * 2 : width;
        byte[] film = new byte[filmWidth * height * 4], other = new byte[width * height * 4];
        Path silent = out.resolve("silent.mp4"), pcm = out.resolve("audio.pcm");
        long[] clock = {0};
        // By a film's clock a display opens at once. What a switch costs the
        // player shows only in real time.
        boolean live = timings && swap > 0 && !video && stills.isEmpty()
                && view.equals("display") && fps == FPS && slow == 1;
        if (stage instanceof SpecialStageDisplays selectable) {
            selectable.displayClock(live ? null : () -> clock[0]);
        }
        List<String> turns = displays.size() > 1 ? displays : List.of(displays.getFirst(), ORIGINAL);
        int last = Math.min(to, run.finishRow() + (spheres || cd ? 0 : EXIT_FADE));
        FadeManager fade = graphics.getFadeManager();
        var entry = new SpecialStageEntryPresentationController();
        long updates = 0, filmed = 0, began = System.nanoTime();
        Process encoder = video ? encoder(filmWidth, silent) : null;
        try (var grabber = new GlReadPixelsGrabber(width, height);
             LiveCaptureAudioHandle sound = audio ? GameServices.audio().beginLiveCaptureAudio(FPS) : null;
             OutputStream sounds = audio ? new java.io.BufferedOutputStream(Files.newOutputStream(pcm)) : null;
             BufferedWriter sums = states ? Files.newBufferedWriter(out.resolve("states.csv")) : null) {
            short[] samples = sound == null ? null : new short[sound.maxStereoFramesPerPacket() * 2];
            int sampleRate = sound == null ? 0 : sound.sampleRate();
            Runnable music = () -> {
                if (sound != null) GameServices.audio().playMusic(stage.getStageMusic());
            };
            entry.begin(stage, false, fade, music);
            int start = Math.max(0, from - WARM_UP);
            long beganLive = 0;
            for (int r = 0; r <= last; r++) {
                if (live && r >= start) {
                    if (r == start) beganLive = System.nanoTime();
                    long due = beganLive + (r - start) * 1_000_000_000L / FPS;
                    LockSupport.parkNanos(due - System.nanoTime());
                }
                // Run each update on its own beat. At 144 Hz the screen gets
                // two or three pictures per row, still exactly 1/144 s apart.
                clock[0] = r * 1_000_000_000L / FPS;
                long first = firstPicture(r), end = firstPicture(r + 1);
                if (r <= run.finishRow()) {
                    updates += run.step();
                    if (sums != null) sums.write(r + "," + Long.toHexString(run.state()) + "\n");
                    loading = run.loading();
                    if (!loading) entry.update(stage, fade, music);
                    if ((spheres || cd) && stage.isFinished()) last = r;
                } else if (r == run.finishRow() + 1) {
                    fade.startFadeToWhite(null, Integer.MAX_VALUE);
                }
                fade.update();
                if (sound != null) {
                    loop.presentOuterFrame(false, false);
                    int count = sound.drainPresentationFrame(samples) * 2;
                    if (r >= from) {
                        for (int i = 0; i < count; i++) {
                            sounds.write(samples[i] & 255);
                            sounds.write(samples[i] >> 8 & 255);
                        }
                    }
                }
                String chosen = turns.get(swap > 0 ? Math.max(0, r - Math.max(0, from)) / swap % turns.size() : 0);
                if (r < from) {
                    if (r >= from - WARM_UP) {
                        // Warm Blue Spheres at the film rate. Changing from 60 Hz on the first
                        // filmed row can repeat a picture. Keep Sonic 2's capture sequence.
                        long until = spheres || cd || fps != FPS ? end : first + 1;
                        for (long i = first; i < until; i++) {
                            clock[0] = pictureTime(i);
                            picture(chosen);
                        }
                    } else if (!stage.isEntryPresentationReady()) {
                        // The displays get ready behind the white screen.
                        picture(chosen);
                    }
                    continue;
                }
                if (encoder == null && !timings && !states && !nearStill(r) && stage.isEntryPresentationReady()) continue;
                for (long i = first; i < end; i++) {
                    clock[0] = pictureTime(i);
                    if (pair || view.equals("difference")) {
                        picture(ORIGINAL, (spheres || cd) && displays.size() == 1 && ORIGINAL.equals(displays.getFirst()));
                        grabber.grabInto(other);
                        if (pair) place(other, film, 0);
                    }
                    timed(chosen);
                    filmed++;
                    if (live) continue; // The query already waited for the GPU. No readback or encoding.
                    byte[] seen = grabber.grab();
                    if (view.equals("difference")) difference(seen, other);
                    place(seen, film, pair ? width : 0);
                    if (encoder != null) encoder.getOutputStream().write(film);
                }
                if (stills.contains(r)) still(film, filmWidth, out.resolve(String.format(Locale.ROOT, "%05d.png", r)));
            }
            if (encoder != null) {
                if (filmed == 0) throw new IOException("No stage pictures in the requested rows");
                encoder.getOutputStream().close();
                if (encoder.waitFor() != 0) throw new IOException("ffmpeg failed; see its messages above");
                if (sounds != null) sounds.close();
                finish(silent, sound == null ? null : pcm, sampleRate);
            }
        } finally {
            if (encoder != null && encoder.isAlive()) {
                encoder.destroyForcibly().waitFor();
            }
        }
        System.out.printf(Locale.ROOT, "%s: %d rows, %d updates, %d pictures in %.1f s; stage %s; %s%n",
                String.join(" / ", displays), last + 1,
                updates, filmed, (System.nanoTime() - began) / 1e9, stage.isFinished() ? "finished" : "not finished",
                glGetString(GL_RENDERER));
        if (timings) System.out.println(report("processor", processor) + "; " + report("graphics", graphicsTime));
        if (timings && swap > 0) System.out.println(report("slowest picture of each of the " + switches.size()
                + " switches" + (live ? " at 60 Hz" : ""), switches));
    }

    private long firstPicture(int row) { return Math.ceilDiv((long) row * fps * slow, FPS); }

    private long pictureTime(long index) { return index * 1_000_000_000L / ((long) fps * slow); }

    /** Nothing else is worth drawing when only stills are wanted. */
    private boolean nearStill(int row) {
        for (int still : stills) {
            if (still >= row && still - row <= WARM_UP) return true;
        }
        return false;
    }

    private void picture(String display) {
        picture(display, false);
    }

    private void picture(String display, boolean nativeReference) {
        if (stage instanceof SpecialStageDisplays selectable) {
            GameServices.configuration().setSessionOverride(selectable.displaySetting(), display);
        }
        if (loading || stage.isEntryFadeToWhiteActive()) {
            // The game still shows the level here, fading to white.
            glClearColor(1, 1, 1, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            return;
        }
        stage.setClearColor();
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        GameServices.camera().setX((short) 0);
        GameServices.camera().setY((short) 0);
        // A second draw of the same tick, with the console viewport. Shift the projection
        // by whole logical dots so even a fractional window scale keeps both samples aligned.
        // CD's plane renderer already centres its H32 region in the projection and owns its scissors.
        int side = cd ? 0 : (logicalWidth - SpecialStageViewport.NATIVE_WIDTH) / 2;
        if (nativeReference && side > 0) {
            int border = Math.round((float) side * width / logicalWidth);
            glEnable(GL_SCISSOR_TEST);
            glScissor(border, 0, width - 2 * border, height);
            graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(-side, logicalWidth - side, 0, 224));
        }
        try {
            stage.setSpecialStageViewport(nativeReference ? SpecialStageViewport.nativeViewport()
                    : SpecialStageViewport.fromLogicalWidth(logicalWidth));
            stage.draw();
            graphics.flush();
        } finally {
            if (nativeReference && side > 0) {
                graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, logicalWidth, 0, 224));
                glDisable(GL_SCISSOR_TEST);
            }
        }
        var ui = graphics.getUiRenderPipeline();
        if (ui != null) ui.renderFadePass();
        int error = glGetError();
        if (error != 0) {
            throw new IllegalStateException(display + ": GL error 0x" + Integer.toHexString(error));
        }
    }

    private void timed(String display) {
        if (!timings) {
            picture(display);
            return;
        }
        glFinish();
        if (query == 0) query = glGenQueries();
        glBeginQuery(GL_TIME_ELAPSED, query);
        long before = System.nanoTime();
        picture(display);
        long took = System.nanoTime() - before;
        processor.add(took);
        glEndQuery(GL_TIME_ELAPSED);
        graphicsTime.add(glGetQueryObjecti64(query, GL_QUERY_RESULT));
        if (requested != null && !requested.equals(display)) {
            switches.add(0L);
            switching = true;
        }
        requested = display;
        if (switching) {
            // Include the picture that nobody sees and the first visible one.
            int i = switches.size() - 1;
            switches.set(i, Math.max(switches.get(i), System.nanoTime() - before));
            switching = stage instanceof SpecialStageDisplays s && !s.shown().display().equals(display);
        }
    }

    private static String report(String name, List<Long> nanos) {
        long[] sorted = nanos.stream().mapToLong(Long::longValue).sorted().toArray();
        if (sorted.length == 0) return name + " not measured";
        return String.format(Locale.ROOT, "%s median %.2f ms, 95%% under %.2f ms, most %.2f ms", name,
                sorted[sorted.length / 2] / 1e6, sorted[(int) (sorted.length * 0.95)] / 1e6, sorted[sorted.length - 1] / 1e6);
    }

    /** OpenGL gives the bottom line first. */
    private void place(byte[] picture, byte[] film, int x) {
        int wide = film.length / height;
        for (int y = 0; y < height; y++) {
            System.arraycopy(picture, (height - 1 - y) * width * 4, film, y * wide + x * 4, width * 4);
        }
    }

    private static void difference(byte[] picture, byte[] original) {
        for (int i = 0; i < picture.length; i++) {
            picture[i] = (byte) ((i & 3) == 3 ? 255 : Math.abs((picture[i] & 255) - (original[i] & 255)));
        }
    }

    private void still(byte[] film, int wide, Path file) throws IOException {
        int[] pixels = new int[wide * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = 0xFF000000 | (film[i * 4] & 255) << 16 | (film[i * 4 + 1] & 255) << 8 | film[i * 4 + 2] & 255;
        }
        ScreenshotCapture.savePNG(new RgbaImage(wide, height, pixels), file);
    }

    private Process encoder(int wide, Path file) throws IOException {
        String ffmpeg = FfmpegEncoder.findFfmpeg().orElseThrow(() -> new IOException("ffmpeg is not on the path")).toString();
        return new ProcessBuilder(ffmpeg, "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgba",
                "-s", wide + "x" + height, "-r", String.valueOf(fps), "-i", "pipe:0",
                "-vf", "scale=out_color_matrix=bt709:out_range=tv", "-c:v", "libx264", "-preset", "veryfast", "-crf", String.valueOf(crf),
                "-pix_fmt", "yuv420p", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
                "-threads", "4", "-g", "60", file.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }

    private void finish(Path silent, Path pcm, int sampleRate) throws Exception {
        Path file = out.resolve(view.equals("both") ? "compare.mp4" : view + ".mp4");
        if (pcm == null) {
            Files.move(silent, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } else {
            Process mux = new ProcessBuilder(FfmpegEncoder.findFfmpeg().orElseThrow().toString(), "-y", "-loglevel", "error",
                    "-i", silent.toString(), "-f", "s16le", "-ar", String.valueOf(sampleRate), "-ac", "2", "-i", pcm.toString(),
                    "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-shortest", "-movflags", "+faststart", file.toString())
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            if (mux.waitFor() != 0) throw new IOException("ffmpeg could not add the sound");
            Files.delete(silent);
            Files.delete(pcm);
        }
        System.out.println(file.toAbsolutePath());
    }
}
