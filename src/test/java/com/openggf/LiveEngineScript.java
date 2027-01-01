package com.openggf;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomManager;
import com.openggf.game.session.EngineContext;
import com.openggf.isolation.PlayerPlatform;
import com.openggf.isolation.SessionLauncher;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.StorageLocations;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.lwjgl.BufferUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static com.openggf.platform.gl.GL.*;
import static org.lwjgl.glfw.GLFW.*;

/**
 * Plays the whole live engine from a script: the real start, frame loop, input route, menus, sound
 * output and picture, in an offscreen window that nobody sees. The script and the engine take turns,
 * one engine frame each, so a script may look at engine state freely between frames. It runs at the
 * speed of the game. Made for the Sprite Studio's proof in the real games.
 */
public final class LiveEngineScript {
    @FunctionalInterface
    public interface Script { void play(LiveEngineScript engine) throws Exception; }

    private final Semaphore scriptTurn = new Semaphore(0), engineTurn = new Semaphore(0);
    private final int width, height;
    private volatile boolean done;
    private volatile Throwable failure;
    private HostWindow.Events events;
    private Path picture;
    private Runnable between;
    private int modifiers;
    private int loudest;
    private java.util.List<com.openggf.platform.HostGamepads.Sample> pads = java.util.List.of();

    /** Standard host input, sampled by the live engine alongside the script's keyboard. */
    public void gamepads(java.util.List<com.openggf.platform.HostGamepads.Sample> devices) {
        pads = java.util.List.copyOf(devices);
    }

    private LiveEngineScript(int width, int height) { this.width = width; this.height = height; }

    /** Runs {@code script} against a fresh engine whose files all live in {@code data}. */
    public static void play(Path data, int width, int height, Consumer<SonicConfigurationService> settings, Script script) {
        play(data, width, height, null, settings, script);
    }

    /**
     * The same in a build that isolates mods, which leaves every package of others to {@code workers}. Without
     * {@code workers} it is an ordinary launch.
     */
    public static void play(Path data, int width, int height, SessionLauncher workers,
                            Consumer<SonicConfigurationService> settings, Script script) {
        var live = new LiveEngineScript(width, height);
        Thread thread = new Thread(() -> {
            live.scriptTurn.acquireUninterruptibly();
            try {
                if (!live.done) script.play(live);
            } catch (Throwable problem) {
                live.failure = problem;
            } finally {
                live.done = true;
                live.engineTurn.release();
            }
        }, "engine script");
        thread.start();
        RomManager.getInstance().setRom(null);
        try {
            Engine.run(workers == null ? live.new Host(data) : live.new Player(data, workers), () -> {
                var base = EngineContext.fromLegacySingletonsForBootstrap();
                var config = SonicConfigurationService.createStandalone(data);
                settings.accept(config);
                return new EngineContext(config, base.graphics(), base.audio(), base.roms(), base.profiler(),
                        base.debugOverlay(), base.playbackDebug(), base.romDetection(), base.crossGameFeatures());
            });
        } finally {
            live.done = true;
            live.scriptTurn.release();
        }
        try { thread.join(10_000); } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
        if (live.failure instanceof RuntimeException problem) throw problem;
        if (live.failure instanceof Error problem) throw problem;
        if (live.failure != null) throw new AssertionError(live.failure);
    }

    // ------------------------------------------------------------------ for the script

    public Engine engine() { return Engine.getInstance(); }

    /** The page that opened with the last dropped file. */
    public ContentImportScreen importPage() { return engine().contentImportScreen(); }

    /** Drops files on the window. */
    public void drop(Path... files) {
        events.filesDropped(java.util.Arrays.stream(files).map(Path::toString).toList());
        frames(2);
    }

    /** Lets the engine play and present one frame. */
    public void frame() {
        engineTurn.release();
        scriptTurn.acquireUninterruptibly();
        if (done) throw new IllegalStateException("The engine stopped before the script was finished");
    }

    /** Does something on the engine's own thread, between two frames. */
    public void inEngine(Runnable work) { between = work; frame(); }

    public void frames(int count) { for (int i = 0; i < count; i++) frame(); }

    public void until(String what, int most, BooleanSupplier ready) {
        for (int i = 0; i < most; i++) {
            if (ready.getAsBoolean()) return;
            frame();
        }
        throw new AssertionError("Waited " + most + " frames for " + what);
    }

    public void hold(int key) { key(key, GLFW_PRESS); }

    public void release(int key) { key(key, GLFW_RELEASE); }

    private void key(int key, int action) {
        int modifier = switch (key) {
            case GLFW_KEY_LEFT_SHIFT -> GLFW_MOD_SHIFT;
            case GLFW_KEY_LEFT_CONTROL -> GLFW_MOD_CONTROL;
            default -> 0;
        };
        modifiers = action == GLFW_PRESS ? modifiers | modifier : modifiers & ~modifier;
        events.key(key, action, modifiers);
    }

    /** Presses and releases a key with the others held, as two engine frames. */
    public void tap(int key, int... held) {
        for (int each : held) hold(each);
        hold(key);
        frames(2);
        release(key);
        for (int each : held) release(each);
        frames(2);
    }

    public void type(String text) { text.codePoints().forEach(events::character); frames(2); }

    /** Moves the pointer to a point of the window. */
    public void point(double x, double y) { events.pointerMoved(x, y); frame(); }

    public void button(int button, boolean down) { events.pointerButton(button, down ? GLFW_PRESS : GLFW_RELEASE); frames(2); }

    public void click(double x, double y) {
        point(x, y);
        frame();
        button(GLFW_MOUSE_BUTTON_LEFT, true);
        button(GLFW_MOUSE_BUTTON_LEFT, false);
    }

    /** Saves the next picture the engine presents. */
    public void picture(Path file) {
        picture = file;
        until("a picture", 120, () -> picture == null);
    }

    /** The loudest sample sent to the sound device since the last call. */
    public int loudest() {
        int peak = loudest;
        loudest = 0;
        return peak;
    }

    // ------------------------------------------------------------------ the host the engine sees

    private final class Player extends Host implements PlayerPlatform {
        private final SessionLauncher workers;

        private Player(Path data, SessionLauncher workers) { super(data); this.workers = workers; }

        @Override public Role modRole() { return Role.PLAYER; }

        @Override public SessionLauncher sessionLauncher() { return workers; }
        @Override public boolean acceptsExternalPackages() { return true; }
    }

    private class Host implements com.openggf.mods.code.ModExecutionHost {
        private final StorageLocations storage;

        private Host(Path data) { storage = StorageLocations.rootedAt(data); }

        @Override public Role modRole() { return com.openggf.mods.code.ModExecutionHost.ordinaryRole(); }

        @Override public HostWindow openWindow(String title, int asked, int askedHeight, HostWindow.Events target) {
            events = target;
            return new Window();
        }
        @Override public StorageLocations storage() { return storage; }
        @Override public com.openggf.platform.HostGamepads gamepads() { return () -> pads; }
        @Override public HostCapabilities capabilities() { return HostCapabilities.DESKTOP; }
        @Override public PcmDevice openPcmDevice(boolean isolated) { return new Speaker(); }
    }

    private final class Window implements HostWindow {
        private final PresentationOffscreenTestContext context = PresentationOffscreenTestContext.openConfigured(width, height,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
        private boolean exit, presented = true;

        @Override public Size size() { return new Size(width, height); }
        @Override public Size framebufferSize() { return size(); }
        @Override public Output output() { return new Output(1, 60); }
        @Override public void pollEvents() {
            // The loop may also turn without a new picture while it waits for its next deadline.
            if (done || !presented) return;
            presented = false;
            scriptTurn.release();
            engineTurn.acquireUninterruptibly();
            if (between == null) return;
            Runnable work = between;
            between = null;
            work.run();
        }
        @Override public void swapBuffers() {
            presented = true;
            if (picture == null) return;
            try { save(picture); }
            catch (IOException problem) { failure = problem; done = true; }
            picture = null;
        }
        @Override public boolean shouldClose() { return exit || done; }
        @Override public void requestExit() { exit = true; }
        @Override public void close() { context.close(); }
    }

    private void save(Path file) throws IOException {
        var pixels = BufferUtils.createByteBuffer(width * height * 4);
        glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int at = ((height - 1 - y) * width + x) * 4;
            image.setRGB(x, y, (pixels.get(at) & 255) << 16 | (pixels.get(at + 1) & 255) << 8 | pixels.get(at + 2) & 255);
        }
        Files.createDirectories(file.toAbsolutePath().getParent());
        ImageIO.write(image, "png", file.toFile());
    }

    /** Uses up sound at the speed a real device does. */
    private final class Speaker implements PcmDevice {
        private static final int RATE = 48_000;
        private final ArrayDeque<Integer> buffers = new ArrayDeque<>();
        private long queued, since = System.nanoTime();

        @Override public int initialize() { return RATE; }
        @Override public void enqueue(short[] pcm, int frames, int rate) {
            for (int i = 0; i < frames * 2; i++) loudest = Math.max(loudest, Math.abs(pcm[i]));
            buffers.add(frames);
            queued += frames;
        }
        @Override public QueueState update() {
            long now = System.nanoTime(), used = (now - since) * RATE / 1_000_000_000L;
            since = now;
            while (used > 0 && !buffers.isEmpty()) {
                int head = buffers.poll(), taken = (int) Math.min(head, used);
                used -= taken;
                queued -= taken;
                if (taken < head) buffers.addFirst(head - taken);
            }
            return new QueueState(buffers.size(), queued, !buffers.isEmpty());
        }
        @Override public void flush() { buffers.clear(); queued = 0; }
        @Override public void pause() { }
        @Override public void resume() { since = System.nanoTime(); }
        @Override public void close() { }
    }
}
