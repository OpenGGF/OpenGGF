package openggf.racing.server.tools;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.net.hub.TrackValidationProfile;
import com.openggf.tools.GameplayCaptureSession;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Records cosmetic poses from fresh ROM-backed GHZ1 controller playback for the
 * October 2026 capacity video. Accepts one movie or a directory of GHZ1 BK2s.
 * No trace rows, positions, rings, clocks or completion flags enter the engine.
 * Each recording owns a fresh no-device boot and ends at natural completion.
 */
public final class TimeAttackRouteTool {
    static final String DEFAULT_MOVIE = "src/test/resources/traces/s1/ghz1_fullrun/ghz1_fullrun.bk2";
    static final int MOVIE_START = 840;
    private static final int MAGIC = 0x47565231;
    private static final int LIMIT = 36000;
    public record Route(List<GhostFrame> frames, int firstInput) {
        public Route {
            frames = List.copyOf(frames);
            if (frames.size() < 2 || frames.size() > LIMIT || firstInput < 0 || firstInput >= frames.size() - 1)
                throw new IllegalArgumentException("invalid recorded route");
        }
    }
    private TimeAttackRouteTool() { }

    public static Route read(Path path) throws IOException {
        long size = Files.size(path);
        if (size < 12 || size > 12L + LIMIT * GhostFrameCodec.BYTES) throw new IOException("route size");
        try (var input = new DataInputStream(Files.newInputStream(path))) {
            if (input.readInt() != MAGIC) throw new IOException("route format");
            int count = input.readInt(), first = input.readInt();
            if (count < 2 || count > LIMIT || size != 12L + count * GhostFrameCodec.BYTES)
                throw new IOException("route frame count");
            List<GhostFrame> frames = new ArrayList<>(count);
            byte[] encoded = new byte[GhostFrameCodec.BYTES];
            for (int i = 0; i < count; i++) { input.readFully(encoded); frames.add(GhostFrameCodec.decode(encoded, 0)); }
            for (int i = 1; i < frames.size(); i++) {
                if (!GhostPackSchedule.withinSpeedLimit(frames.get(i - 1), frames.get(i))) {
                    throw new IOException(path + " frame " + i + " exceeds the relay speed limit of "
                            + TrackValidationProfile.GLOBAL_SPEED_CEILING_PX_PER_FRAME + " px per axis");
                }
            }
            try { return new Route(frames, first); }
            catch (IllegalArgumentException invalid) { throw new IOException("route metadata", invalid); }
        }
    }

    public static void write(Path path, Route route) throws IOException {
        try (var output = new DataOutputStream(Files.newOutputStream(path))) {
            output.writeInt(MAGIC); output.writeInt(route.frames().size()); output.writeInt(route.firstInput());
            byte[] encoded = new byte[GhostFrameCodec.BYTES];
            for (GhostFrame frame : route.frames()) { GhostFrameCodec.encode(frame, encoded, 0); output.write(encoded); }
        }
    }

    private static List<Path> files(Path directory, String extension) throws IOException {
        try (var paths = Files.list(directory)) {
            var selected = paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(extension))
                    .sorted().toList();
            if (selected.isEmpty()) throw new IOException("No " + extension + " files in " + directory);
            return selected;
        }
    }

    static List<Route> readRoutes(Path path) throws IOException {
        if (!Files.isDirectory(path)) return List.of(read(path));
        List<Route> routes = new ArrayList<>();
        for (Path file : files(path, ".ghost")) routes.add(read(file));
        return List.copyOf(routes);
    }

    static void checkPrefix(Bk2Movie movie, Bk2Movie reference) throws IOException {
        if (movie.getFrameCount() <= MOVIE_START || reference.getFrameCount() <= MOVIE_START) {
            throw new IOException(movie.getSourcePath() + ": expected GHZ1 input starting at frame " + MOVIE_START);
        }
        for (int i = 0; i < MOVIE_START; i++) {
            if (!movie.getFrame(i).equals(reference.getFrame(i))) {
                throw new IOException(movie.getSourcePath() + ": ghz1_fullrun boot prefix differs at frame " + i);
            }
        }
    }

    // Keep the recorder's GL, audio and game singletons out of the video JVM
    // and out of subsequent recordings in a batch.
    static void recordInChild(Path root, Path output, Path movie, Path log) throws Exception {
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED", "-Xmx1g", "-Dopenggf.headless.gl=surfaceless-egl",
                "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir"),
                "-cp", System.getProperty("java.class.path"), TimeAttackRouteTool.class.getName(),
                root.toString(), output.toString(), movie.toString()).redirectErrorStream(true)
                .redirectOutput(log.toFile()).start();
        try {
            if (!process.waitFor(120, TimeUnit.SECONDS)) throw new IOException("Route timeout: " + movie);
            if (process.exitValue() != 0) throw new IOException("Failed to record " + movie + ", see " + log);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    private static void batch(Path root, Path output, Path directory) throws Exception {
        var movies = files(directory, ".bk2");
        // Check the complete set before spending time on rendering or leaving partial results.
        var loader = new Bk2MovieLoader();
        var reference = loader.load(root.resolve(DEFAULT_MOVIE));
        for (Path movie : movies) checkPrefix(loader.load(movie), reference);
        Files.createDirectories(output);
        try (var existing = Files.list(output)) {
            if (existing.findAny().isPresent()) throw new IOException("Expected empty output directory: " + output);
        }
        for (Path movie : movies) {
            String name = movie.getFileName().toString();
            Path route = output.resolve(name.substring(0, name.length() - 4) + ".ghost");
            if (Files.exists(route)) throw new IOException("Duplicate output " + route);
            System.out.println("Recording " + movie + " -> " + route);
            recordInChild(root, route, movie, output.resolve(name + ".log"));
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 4 && args[2].equals("--batch")) {
            batch(Path.of(args[0]), Path.of(args[1]), Path.of(args[3]));
            return;
        }
        if (args.length < 2 || args.length > 3)
            throw new IllegalArgumentException("REPOSITORY_ROOT OUTPUT_ROUTE [MOVIE] | REPOSITORY_ROOT OUTPUT_DIR --batch MOVIE_DIR");
        System.setProperty("openggf.headless.gl", "surfaceless-egl");
        AudioManager.getInstance().setBackend(new NullAudioBackend());
        Path root = Path.of(args[0]), output = Path.of(args[1]);
        var loader = new Bk2MovieLoader();
        var reference = loader.load(root.resolve(DEFAULT_MOVIE));
        var movie = args.length == 3 ? loader.load(Path.of(args[2])) : reference;
        checkPrefix(movie, reference);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        List<GhostFrame> frames = new ArrayList<>();
        int first = -1;
        boolean complete = false;
        try (var capture = new GameplayCaptureSession(settings)) {
            capture.boot(root.resolve("Sonic The Hedgehog (W) (REV01) [!].gen"), 0, 0, settings);
            for (int i = MOVIE_START; i < movie.getFrameCount(); i++) {
                var input = movie.getFrame(i);
                if (first < 0 && (input.p1InputMask() != 0 || input.p1ActionMask() != 0)) first = frames.size();
                capture.step(input);
                capture.renderFrame();
                var player = capture.player();
                if (player.getDead()) throw new IllegalStateException("recorded route died at " + i);
                complete = GameServices.gameState().isActCompletionSignalActive();
                frames.add(new GhostFrame(player.getCentreX(), player.getCentreY(), player.getMappingFrame(),
                        player.getRenderHFlip(), player.getRenderVFlip(), complete,
                        player.getPriorityBucket(), player.isHighPriority()));
                if (complete) break;
            }
        }
        if (!complete) throw new IllegalStateException("route did not complete naturally");
        write(output, new Route(frames, first));
        System.out.println("Recorded natural route poses=" + frames.size() + " firstInput=" + first);
    }
}
