package com.openggf.android.scene;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SharedMemory;
import android.util.Log;

import com.openggf.InputBindingFactory;
import com.openggf.SceneTimingLoop;
import com.openggf.android.SceneTestHost;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.session.EngineServices;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.PrelinkedSceneHost;
import com.openggf.mods.code.WorkerRegistration;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneFrameCodec;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.platform.PlatformRuntime;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** No external runner, test hook in the APK, ROM import or player save is required. */
public final class SceneIsolationCheck extends Instrumentation {
    private Path root;
    private ExampleApplication app;
    private String timing;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        timing = args == null ? null : args.getString("timing");
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            app = (ExampleApplication) getTargetContext().getApplicationContext();
            root = Files.createTempDirectory(app.getCacheDir().toPath(), "isolated-scenes");
            assertThat(!android.os.Process.isIsolated(), "Test must run in the host");
            try {
                if (timing == null) {
                    checkTimeout();
                    SceneBrokerCheck.run(root.resolve("protocol"));
                    checkCatalog();
                    result.putString("stream", "SCENE_ISOLATION_OK");
                } else {
                    String rows = new SceneTimingCheck(timing).run(app, root);
                    result.putString("stream", "PAIRED_OK " + rows);
                }
            } finally {
                try (var files = Files.walk(root)) {
                    for (Path path : files.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
                }
            }
            finish(0, result);
        } catch (Throwable failure) {
            Log.e("SceneIsolationCheck", "Isolation check failed", failure);
            result.putString("stream", "SCENE_ISOLATION_FAILED " + failure);
            finish(1, result);
        }
    }

    private void checkCatalog() throws Exception {
        var loader = BundledModSource.class.getClassLoader();
        rejectHostFallback("new-mod", "unreviewed.NewEntry");
        rejectHostFallback(BundledScene.HELLO.owner, "unreviewed.NewEntry");
        rejectHostFallback("new-mod", BundledScene.HELLO.entrypoint);
        PlatformRuntime.install(SceneTestHost.create(app));
        try (var source = BundledModSource.open(loader, Optional.empty(), root.resolve("catalog"),
                ModInputLimits.production())) {
            for (var entry : source.entries()) {
                if (entry instanceof ModDescriptor descriptor && descriptor.containsCode()) {
                    var manifest = descriptor.manifest();
                    app.isolatedStartup(manifest.id(), manifest.baseGame(), manifest.entrypoint());
                }
            }
            for (BundledScene scene : BundledScene.values()) exercise(source, scene);
        } finally {
            PlatformRuntime.clear();
        }
    }

    private void rejectHostFallback(String owner, String entry) {
        try {
            app.isolatedStartup(owner, BundledScene.GAME, entry);
            throw new AssertionError("Unexpected local fallback for " + owner);
        } catch (IllegalStateException expected) {
            // Only reviewed owners and entrypoints can be linked in either process.
        }
    }

    private void exercise(BundledModSource source, BundledScene scene) throws Exception {
        var descriptor = source.entries().stream()
                .filter(ModDescriptor.class::isInstance).map(ModDescriptor.class::cast)
                .filter(entry -> entry.manifest().id().equals(scene.owner)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing bundled scene " + scene.owner));
        var loader = new ModClassLoaderFactory(BundledModSource.class.getClassLoader());
        var catalog = new EffectiveModCatalog(List.of(descriptor));
        Set<String> trusted = Set.of(scene.owner);
        // Even the same bytes and a trust decision cannot enable an external JAR on Android.
        try (var rejected = loader.create(catalog, trusted)) {
            assertThat(rejected.owners().isEmpty() && rejected.rejectedOwners().containsKey(scene.owner),
                    "Code accepted without its verified source");
        }
        try (var runtime = loader.create(catalog, trusted, source)) {
            runtime.installFaultBoundary(new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                    ignored -> new ModStateSaveResult.Saved(), ignored -> {}));
            runtime.newRegistrationPlan();
            var plan = runtime.registrationPlans().get(scene.owner);
            assertThat(plan != null, "Registration failed for " + scene.owner + " "
                    + runtime.rejectedOwners() + " " + runtime.registrationFailures());
            assertThat(plan.startupScene().create() instanceof RemoteScene, "Local execution for " + scene.owner);
            var startup = new PrelinkedSceneHost.Startup(scene.width, plan.startupScene());
            visit(scene, startup);
            if (scene == BundledScene.HELLO) {
                // A different binding fails inside its own fault boundary. A fresh visit
                // must work without reopening a snapshot already owned by this runtime.
                checkDisconnect();
                visit(scene, startup);
            }
        }
    }

    private static PlayerInputState controls(BundledScene scene, int i) {
        int held = scene == BundledScene.HELLO && i < 10 ? SceneButtons.LEFT : 0;
        int action = 0;
        if (scene == BundledScene.FLAPPY) {
            // Let the title finish fading, open Records, go back and start a flight.
            if (i == 40 || i == 50) held = SceneButtons.DOWN;
            if (i == 120 || i == 130) held = SceneButtons.UP;
            if (i == 60 || i == 145) action = InputActionMasks.ACTION_A;
            if (i == 80) action = InputActionMasks.ACTION_B;
        }
        return PlayerInputState.of(held, i == 0 || scene == BundledScene.FLAPPY ? held : 0,
                action, action, false, false);
    }

    private void visit(BundledScene scene, PrelinkedSceneHost.Startup startup) throws Exception {
        var factory = WorkerRegistration.register(scene.owner, BundledScene.GAME, scene.width, startup);
        var host = new ModSceneHost();
        var input = new InputHandler(InputBindingFactory.supplier(EngineServices.current().configuration()));
        var exits = new java.util.ArrayList<String>();
        var services = new SceneServices(null, null, root, null, () -> exits.add("game"), () -> exits.add("master"));
        try {
            host.open(factory, services, 400, 224);
            host.draw(null, null);
            assertThat(!host.recordedFrame().isEmpty(), "Missing initial draw");
            String cadence = SceneTimingLoop.checkCadence(i -> {
                input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(controls(scene, i), PlayerInputState.neutral()));
                host.update(input);
                input.update();
            }, () -> host.draw(null, null));
            for (int i = 0; i < 4; i++) {
                input.setLogicalOverride(LogicalInputSnapshot.neutral());
                host.update(input);
                input.update();
            }
            host.windowFocusChanged(false);
            host.windowFocusChanged(true);
            host.draw(null, null);
            host.draw(null, null);
            assertThat(host.isOpen() && !host.recordedFrame().isEmpty(), "Missing repeated draw");
            if (scene == BundledScene.HELLO) {
                var score = Files.readAllBytes(root.resolve("mods/hello-scene/best.txt"));
                assertThat("1".equals(new String(score, java.nio.charset.StandardCharsets.UTF_8)),
                        "First ring did not reach owner storage");
                input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                        PlayerInputState.of(0, 0, 0, 0, true, true), PlayerInputState.neutral()));
                host.update(input);
                assertThat(exits.equals(List.of("game")), "Wrong destination");
            }
            Log.i("SceneIsolationCheck", scene.owner + " passed with " + cadence);
        } finally {
            host.close();
        }
    }

    private void checkDisconnect() throws Exception {
        var scene = BundledScene.HELLO;
        var binding = new SceneBinding(app);
        var startup = new PrelinkedSceneHost.Startup(scene.width, () -> new RemoteScene(binding, scene));
        var factory = WorkerRegistration.register(scene.owner, BundledScene.GAME, scene.width, startup);
        var host = new ModSceneHost();
        try {
            host.open(factory, new SceneServices(null, null, root, null, null, null), 400, 224);
            binding.unbind();
            // Destruction races the last in-flight message. No visit may resume after disconnect.
            for (int i = 0; i < 100; i++) {
                android.os.SystemClock.sleep(10);
                host.draw(null, null);
            }
            throw new AssertionError("Disconnected worker kept drawing");
        } catch (ModFaultBoundary.CallbackAborted expected) {
            assertThat(!host.isOpen(), "Broken visit retained");
        } finally {
            host.close();
        }
    }

    private void checkTimeout() throws Exception {
        var pair = ParcelFileDescriptor.createSocketPair();
        try (var idle = pair[1]; var mem = SharedMemory.create("timeout", SceneFrameCodec.CAPACITY);
             var channel = new SceneChannel(pair[0], mem, true)) {
            long start = System.nanoTime();
            channel.begin(100);
            try {
                channel.receive(1);
                throw new AssertionError("Missing deadline");
            } catch (IllegalStateException expected) {
                long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                assertThat(expected.getMessage().contains("timed out") && ms >= 95 && ms < 1500,
                        "Wrong timeout " + ms);
            }
        }
    }

    private static void assertThat(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}
