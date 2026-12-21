package com.openggf.android.scene;

import com.openggf.InputBindingFactory;
import com.openggf.IsolatedSceneLoop;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.session.EngineServices;
import com.openggf.mods.code.PrelinkedSceneHost;
import com.openggf.mods.code.WorkerRegistration;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneFrameCodec;
import com.openggf.mods.scene.host.SceneRomLibrary;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.mods.scene.host.SceneSessionInput;
import com.openggf.mods.scene.host.SessionMedia;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * Rehearse Android's real ROM transfer, loop and picture limits before device tests.
 * Run with check_scene_sessions.py (2026-12-21 isolated sessions). This process uses
 * only the project's built-in examples and temporary saves. It provides no isolation.
 */
public final class SceneSessionCheck implements ModScene {
    private final BundledScene scene;
    private final ByteBuffer shared = ByteBuffer.allocateDirect(SceneFrameCodec.CAPACITY).order(ByteOrder.LITTLE_ENDIAN);
    private final ByteBuffer replay = ByteBuffer.allocate(SceneFrameCodec.CAPACITY);
    private final SceneFrameCodec.Writer audit = new SceneFrameCodec.Writer();
    private final SceneSessionInput input = new SceneSessionInput();
    private IsolatedSceneLoop loop;
    private SceneFrameCodec.Reader reader;
    private int updates, pictures, peakOps, peakBytes;

    private SceneSessionCheck(BundledScene scene) {
        this.scene = scene;
    }

    @Override public void enter(SceneContext ctx) {
        reader = new SceneFrameCodec.Reader(ctx.width(), ctx.height());
        try {
            SessionMedia.write(ctx, scene.cartridges(), shared);
            var library = SessionMedia.read(scene.cartridges(), shared.flip());
            if (library == null || !BundledScene.GAME.equals(library.activeGame())
                    || !Set.copyOf(library.availableGames()).equals(Set.copyOf(scene.cartridges()))) {
                throw new AssertionError("Wrong cartridges for " + scene);
            }
            var factory = WorkerRegistration.register(scene.owner, BundledScene.GAME, scene.width, scene.createInWorker());
            var ports = new ModSceneHost.WorkerPorts(input, ctx.audio(), ctx.storage());
            loop = new IsolatedSceneLoop(factory, library, ports, ctx.width(), ctx.height());
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @Override public void update(SceneContext ctx) {
        SceneSessionInput.capture(ctx, shared);
        loop.update(shared.flip());
        if (input.takeStartKeyRead()) SceneSessionInput.claimStartKey(ctx);
        if (loop.exitGame() || loop.exitMaster()) throw new AssertionError("Early exit at " + updates);
        updates++;
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        int bytes = loop.draw(shared);
        reader.replay(canvas, shared, bytes);
        peakBytes = Math.max(peakBytes, bytes);
        pictures++;
    }

    @Override public void focusLost(SceneContext ctx) { loop.focusLost(); }
    @Override public void exit(SceneContext ctx) { if (loop != null) loop.close(); }

    private void picture(ModSceneHost host) {
        host.draw(null, null);
        var ops = host.recordedFrame();
        peakOps = Math.max(peakOps, ops.size());
        audit.write(replay, ops);
        if (shared.rewind().mismatch(replay.flip()) != -1) {
            throw new AssertionError("Picture mismatch in " + scene + " after tick " + updates);
        }
    }

    private void exercise(Map<String, Path> paths) throws IOException {
        var host = new ModSceneHost();
        var startup = new PrelinkedSceneHost.Startup(scene.width, () -> this);
        var factory = WorkerRegistration.register(scene.owner, BundledScene.GAME, scene.width, startup);
        var controls = new InputHandler(InputBindingFactory.supplier(EngineServices.current().configuration()));
        try (var library = SceneRomLibrary.open(paths)) {
            var services = new SceneServices(null, library.rom(BundledScene.GAME), Path.of("saves").toAbsolutePath(),
                    null, null, null, library);
            host.open(factory, services, 400, 224);
            try {
                picture(host);
                for (int i = 0; i < 1600; i++) {
                    controls.setLogicalOverride(LogicalInputSnapshot.ofPlayers(pad(i), PlayerInputState.neutral()));
                    host.update(controls);
                    controls.update();
                    if (i == 150) {
                        host.windowFocusChanged(false);
                        host.windowFocusChanged(true);
                    }
                    // The host may catch up before the next draw, or repeat a picture without a tick.
                    if (i % 11 > 2) picture(host);
                    if (i % 11 == 10) picture(host);
                }
                if (updates != 1600 || pictures != 1308 || peakOps == 0) throw new AssertionError("Missing work");
                System.out.printf("%s matched %d ticks, %d pictures. Peak %d draws, %d bytes.%n",
                        scene, updates, pictures, peakOps, peakBytes);
            } finally {
                host.close();
            }
        }
    }

    private PlayerInputState pad(int i) {
        if (scene == BundledScene.FLAPPY && i < 240) {
            // Stay through the full menu fade, select Records, go back, then start a flight.
            // Confirming as soon as Play appears skips the busiest font frames.
            int dir = switch (i) {
                case 60, 80 -> SceneButtons.DOWN;
                case 180, 200 -> SceneButtons.UP;
                default -> 0;
            };
            int action = switch (i) {
                case 100, 220 -> InputActionMasks.ACTION_A;
                case 140 -> InputActionMasks.ACTION_B;
                default -> 0;
            };
            return PlayerInputState.of(dir, dir, action, action, false, false);
        }
        int dir = i % 100 < 50 ? SceneButtons.LEFT : SceneButtons.RIGHT;
        int action = i == 30 || i == 132 || i % 63 == 51 ? InputActionMasks.ACTION_A : 0;
        return PlayerInputState.of(dir, i % 50 == 0 ? dir : 0, action, action, false, false);
    }

    public static void main(String[] args) throws IOException {
        var paths = Map.of("s1", Path.of(System.getProperty("sonic1.rom.path")),
                "s2", Path.of(System.getProperty("sonic2.rom.path")),
                "s3k", Path.of(System.getProperty("s3k.rom.path")));
        for (var scene : BundledScene.values()) new SceneSessionCheck(scene).exercise(paths);
    }
}
