package com.openggf.android.scene;

import static com.openggf.android.scene.SceneChannel.*;

import android.os.ParcelFileDescriptor;
import android.os.SharedMemory;
import com.openggf.mods.code.PrelinkedSceneHost;
import com.openggf.mods.code.WorkerRegistration;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneFrameCodec;
import com.openggf.mods.scene.host.SceneServices;

import java.nio.file.Files;
import java.nio.file.Path;

/** Try malformed requests at the host boundary with real visit storage and a local socket pair. */
final class SceneBrokerCheck implements ModScene {
    private final SceneChannel host;
    private final SceneChannel worker;

    private SceneBrokerCheck(SceneChannel host, SceneChannel worker) {
        this.host = host;
        this.worker = worker;
    }

    static void run(Path root) throws Exception {
        var pair = ParcelFileDescriptor.createSocketPair();
        try (var left = pair[0]; var right = pair[1];
             var memory = SharedMemory.create("broker-check", SceneFrameCodec.CAPACITY);
             var server = new SceneChannel(left, memory, true);
             var client = new SceneChannel(right, memory, true)) {
            var visit = new ModSceneHost();
            var startup = new PrelinkedSceneHost.Startup(0, () -> new SceneBrokerCheck(server, client));
            var factory = WorkerRegistration.register(BundledScene.HELLO.owner, BundledScene.GAME, 0, startup);
            try {
                visit.open(factory, new SceneServices(null, null, root, null, null, null), 320, 224);
            } finally {
                visit.close();
            }
        }
        if (Files.exists(root.resolve("mods/eggmans-sky/expedition.txt"))) {
            throw new AssertionError("Cross-owner write");
        }
    }

    @Override public void enter(SceneContext ctx) {
        var broker = new SceneBroker(BundledScene.HELLO);
        host.begin(2000);
        worker.begin(2000);
        worker.buffer().put((byte) 0xff);
        reject(() -> broker.serve(ctx, host, UPDATE, new Message(1, WRITE, 0, 0, 1), 1));
        worker.buffer().put((byte) '4');
        var write = new Message(1, WRITE, 0, 0, 1);
        reject(() -> broker.serve(ctx, host, UPDATE, write, 0));
        reject(() -> broker.serve(ctx, host, DRAW, write, 1));
        reject(() -> broker.serve(ctx, host, UPDATE, new Message(1, WRITE, 1, 0, 1), 1));
        reject(() -> broker.serve(ctx, host, UPDATE, new Message(1, READ, -1, 0, 0), 0));
        reject(() -> broker.serve(ctx, host, UPDATE, new Message(1, MUSIC, 256, 0, 0), 0));
        reject(() -> broker.serve(ctx, host, UPDATE, new Message(1, CLIP, 0, 0, 1), 1));
        reject(() -> new SceneBroker(BundledScene.SKY).serve(ctx, host, UPDATE, write, 1));
        if (ctx.storage().read("best.txt").isPresent()) throw new AssertionError("Rejected save persisted");

        if (broker.serve(ctx, host, UPDATE, write, 1) != 1 || worker.receive(1).argument() != 1
                || !"4".equals(ctx.storage().read("best.txt").orElse(""))) {
            throw new AssertionError("Owner write failed");
        }
        reject(() -> broker.serve(ctx, host, UPDATE, new Message(2, READ, 0, 0, 0), 0));
        worker.send(2, READ, 0, 0, 0);
        reject(() -> host.receive(3));
    }

    private static void reject(Runnable attempt) {
        try {
            attempt.run();
            throw new AssertionError("Invalid request accepted");
        } catch (IllegalStateException expected) {
            if (expected.getMessage().contains("timed out")) throw expected;
        }
    }

    @Override public void update(SceneContext ctx) { }
    @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
}
