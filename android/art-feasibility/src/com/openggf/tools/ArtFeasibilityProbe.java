package com.openggf.tools;

import com.openggf.platform.Records;

import com.openggf.Engine;
import com.openggf.GameLoop;
import com.openggf.audio.LiveCaptureAudioHandle;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameServices;
import com.openggf.game.save.SaveManager;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Same headless workload and sampled state on ART and HotSpot. */
public final class ArtFeasibilityProbe {
    public static final int BENCHMARK_FRAMES = 3600;
    private static final int REWIND_SECONDS = 10;
    private static final int RIGHT = AbstractPlayableSprite.INPUT_RIGHT;
    private static final LogicalInputSnapshot PRESS_RIGHT = input(RIGHT);
    private static final LogicalInputSnapshot HOLD_RIGHT = input(0);

    private ArtFeasibilityProbe() {}

    public static void main(String[] args) throws Exception {
        System.out.println(run(Path.of(args[0]), Path.of(args[1]), args[2], args[3],
                Boolean.parseBoolean(args[4]), args.length > 5 ? Integer.parseInt(args[5]) : BENCHMARK_FRAMES,
                unused -> null, unused -> {}));
    }

    public static String run(Path rom, Path output, String game, String fm, boolean rewind, int frames,
            Function<String, String> runtimeStat, Consumer<Boolean> frameWindow) throws Exception {
        require(frames >= 60, "at least 60 frames are needed");
        Files.createDirectories(output);
        boolean audio = !fm.equals("off");
        EngineContext services = EngineContext.fromLegacySingletonsForBootstrap();
        SonicConfigurationService config = services.configuration();
        config.setSessionOverride(SonicConfiguration.TEST_MODE_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, audio);
        if (audio) config.setSessionOverride(SonicConfiguration.AUDIO_FM_CORE, fm);
        config.setSessionOverride(SonicConfiguration.REWIND_HISTORY_SECONDS, REWIND_SECONDS);
        config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "never");
        try (var boot = openHeadless(services)) {
            GameLoop loop = boot.boot(rom, 0, 0, 0L);
            String actualGame = GameServices.module().getGameId().code();
            require(game.equals(actualGame), "ROM resolved to " + actualGame);
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, rewind);
            try (var capture = audio ? services.audio().beginLiveCaptureAudio(60) : null) {
                return measure(output, game, fm, rewind, frames, runtimeStat, frameWindow, loop, capture);
            }
        }
    }

    // The iOS startup check stops before loading a cartridge, with the same graphics lifecycle.
    static HeadlessGameBoot openHeadless(EngineContext services) {
        return new HeadlessGameBoot(320, 224, services, new NoGraphics(services));
    }

    private static String measure(Path output, String game, String fm, boolean rewind, int frames,
            Function<String, String> runtimeStat, Consumer<Boolean> frameWindow, GameLoop loop,
            LiveCaptureAudioHandle capture) throws Exception {
        String name = game + "-" + fm + "-" + rewind;
        short[] pcm = capture == null ? null : new short[capture.maxStereoFramesPerPacket() * 2];
        long[] frameNs = new long[frames];
        long[] audioNs = new long[frames];
        State[] states = new State[frames];
        Runtime runtime = Runtime.getRuntime();
        Gc before = Gc.read(runtimeStat);
        long peak = used(runtime);
        long packets = 0;
        long nonzeroSamples = 0;
        int mostHistory = 0;
        System.out.println("ARTPROBE frames-begin " + name);
        frameWindow.accept(true);
        try {
            for (int frame = 0; frame < frames; frame++) {
                loop.getInputHandler().setLogicalOverride(frame == 0 ? PRESS_RIGHT : HOLD_RIGHT);
                long start = System.nanoTime();
                step(loop);
                long audioStart = System.nanoTime();
                int samples = 0;
                if (capture != null) {
                    Engine.presentOuterAudioFrame(loop, false, false);
                    samples = capture.drainPresentationFrame(pcm) * 2;
                }
                long end = System.nanoTime();
                frameNs[frame] = end - start;
                audioNs[frame] = end - audioStart;
                if (samples > 0) packets++;
                for (int sample = 0; sample < samples; sample++) {
                    if (pcm[sample] != 0) nonzeroSamples++;
                }
                peak = Math.max(peak, used(runtime));
                states[frame] = state(loop);
                if (rewind) {
                    var controller = SessionManager.getCurrentGameplayMode().getRewindController();
                    if (controller != null) {
                        mostHistory = Math.max(mostHistory, controller.currentFrame() - controller.earliestAvailableFrame());
                    }
                }
            }
        } finally {
            frameWindow.accept(false);
        }
        System.out.println("ARTPROBE frames-end " + name);
        Gc gc = Gc.read(runtimeStat).minus(before);
        try (var writer = Files.newBufferedWriter(output.resolve(name + ".csv"))) {
            writer.write("mode,zone,act,clock,x,y,xSpeed,ySpeed,groundSpeed,cameraX,cameraY,rng,rings,score\n");
            for (State row : states) {
                writer.write(row.csv());
                writer.newLine();
            }
        }

        String restored = rewind ? checkRewind(loop, states) : "off";
        String persistence;
        try {
            checkPersistence(output);
            persistence = "pass";
        } catch (Exception | LinkageError failure) {
            failure.printStackTrace();
            persistence = failure.toString();
        }
        require(capture == null || packets > 0 && nonzeroSamples > 0, "FM produced no audible samples");
        Arrays.sort(frameNs);
        Arrays.sort(audioNs);
        return String.format(Locale.ROOT,
                "%s frames=%d medianMs=%.3f p99Ms=%.3f audioMedianMs=%.3f audioP99Ms=%.3f"
                        + " peakBytes=%d limitBytes=%d gcCount=%d gcTimeMs=%d blockingGcMs=%d"
                        + " pcmPackets=%d nonzeroSamples=%d mostHistory=%d rewind=%s persistence=%s",
                name, frames, medianMs(frameNs), p99Ms(frameNs), medianMs(audioNs), p99Ms(audioNs),
                peak, runtime.maxMemory(), gc.count, gc.timeMs, gc.blockingMs,
                packets, nonzeroSamples, mostHistory, restored, persistence);
    }

    private static String checkRewind(GameLoop loop, State[] states) {
        var input = loop.getInputHandler();
        int key = GameServices.configuration().getInt(SonicConfiguration.LIVE_REWIND_KEY);
        var controller = SessionManager.getCurrentGameplayMode().getRewindController();
        if (controller == null) return "no-controller";
        int history = controller.currentFrame() - controller.earliestAvailableFrame();
        input.handleKeyEvent(key, 1); // GLFW press
        for (int i = 0; i < 4; i++) step(loop);
        State restored = state(loop);
        input.handleKeyEvent(key, 0); // GLFW release
        step(loop);
        for (int frame = states.length - 2; frame >= states.length - 60; frame--) {
            if (restored.equals(states[frame]) && !restored.equals(states[states.length - 1])) {
                return "restored-row-" + (frame + 1) + "-retained-" + history;
            }
        }
        return "failed-from-clock-" + states[states.length - 1].clock + "-to-" + restored.clock + "-retained-" + history + "-key-" + key;
    }

    private static void step(GameLoop loop) {
        GameServices.level().skipPendingInitialTitleCardPresentation();
        loop.step();
    }

    private static State state(GameLoop loop) {
        var level = GameServices.level();
        var player = GameServices.sprites().getMainPlayable();
        var camera = GameServices.camera();
        return new State(loop.getCurrentGameMode().name(), level.getCurrentZone(), level.getCurrentAct(),
                level.getFrameCounter(), player.getCentreX(), player.getCentreY(),
                player.getXSpeed(), player.getYSpeed(), player.getGSpeed(), camera.getX(), camera.getY(),
                GameServices.rng().getSeed(), player.getRingCount(), GameServices.gameState().getScore());
    }

    static void checkPersistence(Path output) throws Exception {
        Path configDir = Files.createDirectories(output.resolve("config-check"));
        Files.write(configDir.resolve("config.yaml"), "audio:\n  fmCore: accurate\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var config = SonicConfigurationService.createStandalone(configDir);
        require(config.getString(SonicConfiguration.AUDIO_FM_CORE).equals("accurate"), "YAML config");
        var saves = new SaveManager(output.resolve("save-check"));
        Map<String, Object> payload = Map.of("score", 1234);
        saves.writeSlot("s1", 0, payload);
        require(saves.readSlotSummary("s1", 0).payload().equals(payload), "JSON save round trip");
        var components = Records.components(PlayerInputState.class);
        require(Records.isRecord(PlayerInputState.class)
                && components.size() == 6 && components.get(0).name().equals("heldMask")
                && components.get(0).accessor().invoke(HOLD_RIGHT.player1()).equals(RIGHT), "record reflection");
        ByteBuffer buffer = ByteBuffer.allocate(8);
        buffer.putInt(123).flip();
        require(buffer.getInt() == 123 && !buffer.hasRemaining(), "buffer flip");
    }

    private static long used(Runtime runtime) {
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static double medianMs(long[] sorted) {
        return (sorted[sorted.length / 2 - 1] + sorted[sorted.length / 2]) / 2_000_000.0;
    }

    private static double p99Ms(long[] sorted) {
        return sorted[(int) Math.ceil(sorted.length * 0.99) - 1] / 1_000_000.0;
    }

    private static void require(boolean success, String reason) throws IOException {
        if (!success) throw new IOException(reason);
    }

    private static LogicalInputSnapshot input(int pressed) {
        return LogicalInputSnapshot.ofPlayers(PlayerInputState.of(RIGHT, pressed, 0, 0, false, false),
                PlayerInputState.neutral());
    }

    private record State(String mode, int zone, int act, int clock, int x, int y, int xSpeed, int ySpeed,
                         int groundSpeed, int cameraX, int cameraY, long rng, int rings, int score) {
        String csv() {
            return mode + "," + zone + "," + act + "," + clock + "," + x + "," + y + "," + xSpeed + ","
                    + ySpeed + "," + groundSpeed + "," + cameraX + "," + cameraY + "," + rng + "," + rings + "," + score;
        }
    }

    private record Gc(long count, long timeMs, long blockingMs) {
        static Gc read(Function<String, String> stat) {
            return new Gc(value(stat.apply("art.gc.gc-count")), value(stat.apply("art.gc.gc-time")),
                    value(stat.apply("art.gc.blocking-gc-time")));
        }

        Gc minus(Gc before) {
            return new Gc(delta(count, before.count), delta(timeMs, before.timeMs),
                    delta(blockingMs, before.blockingMs));
        }

        private static long delta(long after, long before) {
            return before < 0 || after < 0 ? -1 : after - before;
        }

        private static long value(String value) {
            return value == null ? -1 : Long.parseLong(value);
        }
    }

    private record NoGraphics(EngineContext services) implements HeadlessGameBoot.NativeGlLifecycle {
        @Override public void initialize(HeadlessGameBoot boot) {
            EngineServices.configure(services);
            services.graphics().initHeadless();
        }

        @Override public void close(HeadlessGameBoot boot) {
            services.graphics().cleanup();
        }
    }
}
