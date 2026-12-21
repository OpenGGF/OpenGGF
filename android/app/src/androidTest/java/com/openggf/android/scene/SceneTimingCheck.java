package com.openggf.android.scene;

import static android.opengl.GLES30.GL_COLOR_BUFFER_BIT;
import static android.opengl.GLES30.glClear;
import static android.opengl.GLES30.glFinish;

import com.openggf.SceneTimingLoop;
import com.openggf.android.SceneTestSurface;
import com.openggf.mods.code.PrelinkedSceneHost;
import com.openggf.mods.code.WorkerRegistration;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.host.SceneFrameCodec;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.concurrent.locks.LockSupport;
import java.util.zip.CRC32;

/**
 * Compare this APK's isolated visits with the same built-in code running locally.
 * Android scene isolation, 2026-12-21. Run with -e timing full (or quick for a smoke check).
 * Only this instrumentation APK has an in-process control. No ROMs or live audio.
 */
final class SceneTimingCheck {
    private static final long PERIOD = 1_000_000_000L / 60;
    private final EnumMap<BundledScene, String> matches = new EnumMap<>(BundledScene.class);
    private final ByteBuffer audit = ByteBuffer.allocateDirect(SceneFrameCodec.CAPACITY);
    private final int frames, rounds, warmup;

    SceneTimingCheck(String mode) {
        if (!mode.equals("quick") && !mode.equals("full")) throw new IllegalArgumentException("Unknown timing mode");
        boolean full = mode.equals("full");
        frames = full ? 360 : 64;
        rounds = full ? 4 : 1;
        warmup = full ? 120 : 30;
    }

    String run(ExampleApplication app, Path root) throws Exception {
        var results = new JSONArray();
        try (var gl = new SceneTestSurface()) {
            checkProjection(gl, root);
            var scenes = BundledScene.values();
            for (int round = 0; round < rounds; round++) {
                for (int i = 0; i < scenes.length; i++) {
                    var scene = scenes[(round + i) % scenes.length];
                    boolean remoteFirst = (round + scene.ordinal()) % 2 == 0;
                    for (boolean isolated : new boolean[]{remoteFirst, !remoteFirst}) {
                        Path dir = Files.createTempDirectory(root, "visit");
                        results.put(trial(app, dir, gl, scene, round, isolated));
                    }
                }
            }
        }
        return results.toString();
    }

    private void checkProjection(SceneTestSurface gl, Path root) throws Exception {
        var startup = new PrelinkedSceneHost.Startup(0, () -> new ModScene() {
            @Override public void enter(SceneContext ctx) { }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
                canvas.draw(new SceneImage(1, 2, new int[]{0xFFFF0000, 0xFF0000FF}), 0, 0);
            }
        });
        var factory = WorkerRegistration.register("orientation-check", BundledScene.GAME, 0, startup);
        try (var loop = new SceneTimingLoop(factory, root)) {
            glClear(GL_COLOR_BUFFER_BIT);
            loop.draw();
            gl.checkOrientation();
        }
    }

    private JSONObject trial(ExampleApplication app, Path dir, SceneTestSurface gl, BundledScene scene,
                             int round, boolean isolated) throws Exception {
        long[] complete = new long[frames], update = new long[frames];
        CRC32 commands = new CRC32(), pixels = new CRC32();
        var writer = new SceneFrameCodec.Writer();
        int overBudget = 0;
        long first = 0, ops = 0, started = System.nanoTime();
        var entry = isolated ? app.isolatedStartup(scene.owner, BundledScene.GAME, scene.entrypoint)
                : scene.createInWorker();
        var factory = WorkerRegistration.register(scene.owner, BundledScene.GAME, scene.width, entry);
        try (var loop = new SceneTimingLoop(factory, dir)) {
            long next = 0;
            for (int i = 0; i < warmup + frames; i++) {
                // Exercise movement in Hello. Keep the other titles on their animated menus
                // to include the dense Flappy text and avoid a wall-clock seeded galaxy.
                int held = 0;
                if (scene == BundledScene.HELLO) {
                    held = (i / 10) % 2 == 0 ? SceneButtons.RIGHT : SceneButtons.LEFT;
                    if (i % 47 == 0) held |= SceneButtons.A;
                }
                long delay;
                while ((delay = next - System.nanoTime()) > 0) LockSupport.parkNanos(delay);
                long begin = System.nanoTime();
                loop.step(held);
                long afterUpdate = System.nanoTime();
                glClear(GL_COLOR_BUFFER_BIT);
                loop.draw();
                glFinish();
                long end = System.nanoTime();
                next = begin + PERIOD;
                if (i == 0) first = end - started;
                if (i >= warmup) {
                    update[i - warmup] = afterUpdate - begin;
                    complete[i - warmup] = end - begin;
                    if (end - begin > PERIOD) overBudget++;
                }
                // Validation and the 60 Hz wait stay outside the timed interval.
                var picture = loop.picture();
                ops += picture.size();
                writer.write(audit, picture);
                audit.flip();
                commands.update(audit);
                if (i % 30 == 0 || i == warmup + frames - 1) gl.sample(pixels);
                gl.checkGl();
            }
        }
        String signature = commands.getValue() + "/" + pixels.getValue() + "/" + ops;
        String previous = matches.put(scene, signature);
        if (previous != null && !signature.equals(previous)) {
            throw new AssertionError(scene + " round " + round + " mismatch " + signature + " vs " + previous);
        }
        Arrays.sort(update);
        Arrays.sort(complete);
        return new JSONObject().put("scene", scene.name()).put("round", round).put("isolated", isolated)
                .put("match", signature).put("frames", frames).put("slow", overBudget).put("first", first)
                .put("median", complete[(frames - 1) / 2]).put("p95", complete[(frames * 95 - 1) / 100])
                .put("p99", complete[(frames * 99 - 1) / 100]).put("max", complete[frames - 1])
                .put("update", update[(frames - 1) / 2]);
    }
}
