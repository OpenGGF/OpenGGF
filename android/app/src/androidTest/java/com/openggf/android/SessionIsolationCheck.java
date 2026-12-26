package com.openggf.android;

import android.app.Application;
import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import com.openggf.io.ModInputLimits;
import com.openggf.isolation.CreatorSceneCheck;
import com.openggf.isolation.PackInspectionCheck;
import com.openggf.isolation.SessionClient;
import com.openggf.isolation.SessionPlan;
import com.openggf.isolation.SessionProfiles;
import com.openggf.isolation.probe.FrameTransfer;
import com.openggf.platform.android.AndroidCompat;
import com.openggf.isolation.SessionTransport;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.ModCatalogue;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

/**
 * Runs in the player process of the isolatedMods build. Needs no imported game, test hook
 * in the APK or player save. Checks that the player never links mod code, that every
 * launch gets its own isolated worker, and that each independent control ends a worker.
 */
public final class SessionIsolationCheck extends Instrumentation {
    private static final String TAG = "SessionIsolationCheck";
    private static final long DEATH_MS = 5_000;
    private Path root;
    private Application app;
    private boolean requireHybrid;
    private boolean checkAll;
    private boolean timing;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        requireHybrid = args != null && "true".equals(args.getString("requireHybrid"));
        checkAll = args != null && "true".equals(args.getString("checkAll"));
        timing = args != null && "true".equals(args.getString("timing"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            app = (Application) getTargetContext().getApplicationContext();
            // The player and the isolated service must use the APK variant for their handshake.
            assertThat(BuildConfig.VERSION_NAME.equals(com.openggf.version.AppVersion.identity().baseVersion()),
                    "Player did not use the APK version");
            root = Files.createTempDirectory(app.getCacheDir().toPath(), "isolated-sessions");
            assertThat(!android.os.Process.isIsolated(), "Check must run in the player");
            // Positive controls for the three negative preconditions on every service bind.
            assertThat(android.os.Process.myUid() == app.getApplicationInfo().uid, "Wrong player UID");
            assertThat(app.checkSelfPermission(android.Manifest.permission.INTERNET)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED, "Expected sideload permission");
            var data = new java.io.File(app.getApplicationInfo().dataDir);
            assertThat(data.canRead() && data.canWrite() && data.canExecute(), "Missing app storage");
            try {
                checkWithdrawalPath();
                SessionCatalogCheck.run(root);
                checkWorkerTypesRefuseThePlayer();
                if (android.os.Build.VERSION.SDK_INT >= 34) checkCallbackCaller();
                checkPlayerNeverLinksCode();
                checkDexParser();
                checkLaunches();
                checkGame();
                checkImportedGames();
            } finally {
                try (var files = Files.walk(root)) {
                    for (Path path : files.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
                }
            }
            result.putString("stream", "SESSION_ISOLATION_OK");
            finish(0, result);
        } catch (Throwable failure) {
            Log.e(TAG, "Isolation check failed", failure);
            result.putString("stream", "SESSION_ISOLATION_FAILED " + failure);
            finish(1, result);
        }
    }

    /** Exercise the player path even on Android 10 where /data/user/0 is a system alias. */
    private void checkWithdrawalPath() throws IOException {
        var files = new AndroidHost(null, app).storage().files();
        assertThat(Files.isSameFile(files, app.getFilesDir().toPath()), "Wrong player storage");
        var temporary = Files.createTempDirectory(files, "session-path-");
        var store = temporary.resolve("webzone-packs");
        try {
            assertThat(CatalogueClient.sessionWithdrawals(temporary, null).isEmpty(), "Fresh session blocked");
            Files.createSymbolicLink(store, root);
            try {
                CatalogueClient.sessionWithdrawals(temporary, null);
                throw new AssertionError("Followed a linked withdrawal store");
            } catch (IOException expected) {
                Log.i(TAG, "Player storage accepted and linked catalogue refused");
            }
        } finally {
            Files.deleteIfExists(store);
            Files.delete(temporary);
        }
    }

    /** Verify an ordinary engine intake under a proxy without linking any mod in the player. */
    private static void checkCallbackCaller() {
        class Intake {
            static Class<?> actualCaller() {
                return com.openggf.util.EngineCallerAccess.callerOutside(Intake.class);
            }
        }
        class Callback implements java.lang.reflect.InvocationHandler {
            private Class<?> caller() { return Intake.actualCaller(); }

            @Override public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                return caller();
            }
        }
        var probe = (java.util.function.Supplier<?>) java.lang.reflect.Proxy.newProxyInstance(
                SessionIsolationCheck.class.getClassLoader(), new Class<?>[]{java.util.function.Supplier.class},
                new Callback());
        assertThat(probe.get() == Callback.class, "Proxy callback lost its exact caller");
    }

    private void checkWorkerTypesRefuseThePlayer() {
        expectSecurity(AndroidWorkerPlatform::new, "Worker platform constructed in the player");
        expectSecurity(() -> OffscreenEgl.open(320, 224), "Offscreen GL opened in the player");
    }

    /** Even the build's own verified examples, with a trust decision, never link here. */
    private void checkPlayerNeverLinksCode() throws IOException {
        var host = new AndroidHost(null, app);
        assertThat(host.sessionLauncher() != null && host.capabilities().codeMods(),
                "The examples build must offer isolated sessions");
        var loader = BundledModSource.class.getClassLoader();
        int checked = 0;
        try (var source = BundledModSource.open(loader, Optional.empty(), root.resolve("catalog"),
                ModInputLimits.production())) {
            var factory = new ModClassLoaderFactory(loader);
            for (var entry : source.entries()) {
                if (!(entry instanceof ModDescriptor descriptor) || !descriptor.containsCode()) continue;
                String owner = descriptor.manifest().id();
                try (ModRuntime runtime = factory.create(new EffectiveModCatalog(List.of(descriptor)),
                        Set.of(owner), source)) {
                    var rejection = runtime.rejectedOwners().get(owner);
                    assertThat(runtime.owners().isEmpty() && rejection != null
                            && rejection.reason() == ModRuntime.RejectionReason.VALIDATION_FAILED,
                            "Player linked " + owner);
                }
                checked++;
            }
        }
        assertThat(checked > 0, "No bundled code examples to check");
        Log.i(TAG, "Player refused all " + checked + " code examples");
    }

    /** A real D8 output: this APK's own DEX files. Any changed byte is refused. */
    private void checkDexParser() throws IOException {
        var names = new HashSet<String>();
        byte[] sample = null;
        try (var apk = new ZipFile(app.getPackageCodePath())) {
            for (var entries = apk.entries(); entries.hasMoreElements();) {
                var entry = entries.nextElement();
                if (!entry.getName().matches("classes[0-9]*\\.dex")) continue;
                try (var input = apk.getInputStream(entry)) {
                    byte[] dex = AndroidCompat.readAllBytes(input);
                    names.addAll(DexClassNames.read(dex, true));
                    if (sample == null) sample = dex;
                }
            }
        }
        assertThat(names.contains(IsolatedSessionService.class.getName())
                && names.contains(AndroidWorkerPlatform.class.getName()), "DEX class names were not read");
        byte[] changed = sample.clone();
        changed[changed.length - 1] ^= 1;
        expectInvalid(changed);
        expectInvalid(java.util.Arrays.copyOf(sample, sample.length - 1));
        expectInvalid(java.util.Arrays.copyOf(sample, 0x40));
    }

    /** Exercise the production Binder, engine, renderer and exit handshake without a player's ROMs. */
    private void checkGame() throws Exception {
        var loader = BundledModSource.class.getClassLoader();
        int count = 0;
        boolean hello = false;
        try (var source = BundledModSource.open(loader, Optional.empty(), root.resolve("game"),
                ModInputLimits.production())) {
            for (var entry : source.entries()) {
                assertThat(entry instanceof ModDescriptor, "Invalid bundled package");
                ModDescriptor descriptor = (ModDescriptor) entry;
                String id = descriptor.manifest().id();
                if (checkAll || "hello-scene".equals(id)) {
                    Log.i(TAG, "Checking included " + id);
                    runGame(SessionPlan.Artifact.local(descriptor.jarPath()));
                    count++;
                    hello |= "hello-scene".equals(id);
                }
            }
        }
        assertThat(hello, "No bundled Hello Scene");
        Log.i(TAG, "Verified " + count + " prelinked packages");
    }

    private void checkImportedGames() throws Exception {
        var host = new AndroidHost(null, app);
        assertThat(host.acceptsExternalPackages(), "Sideload build must allow data packages");
        assertThat(host.acceptsCreatorCode() == (android.os.Build.VERSION.SDK_INT >= 34),
                "Wrong sideload policy for this API");
        Path data = root.resolve("data.jar");
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(data))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("META-INF/openggf-mod.yaml"));
            zip.write(("formatVersion: 1\nid: test-data\nname: Test Data\nversion: 1.0.0\n"
                    + "authors: [OpenGGF]\ndescription: Data package\nengineApiRange: \""
                    + com.openggf.mods.ModApiVersion.CURRENT
                    + "\"\ntype: patch\nbaseGame: s2\ndependencies: []\naudioOverrides: {129: theme}\nartOverrides: {}\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.putNextEntry(new java.util.zip.ZipEntry("audio/audio-manifest.yaml"));
            zip.write(("formatVersion: 1\ntracks:\n  - id: theme\n    assetPath: audio/theme.ogg\n"
                    + "    loop: true\n    loopStartFrame: 0\n    gain: 0.25\n    tempoEffects: true\nsfx: []\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.putNextEntry(new java.util.zip.ZipEntry("audio/theme.ogg"));
            try (var ogg = getContext().getAssets().open("generated-silence-8000-mono.ogg")) {
                zip.write(AndroidCompat.readAllBytes(ogg));
            }
        }
        var pin = SessionPlan.Artifact.local(data);
        try (var worker = (IsolatedSessionLauncher.Transport) host.sessionLauncher().launch()) {
            var listing = new ModCatalogue.Release("test-data", "1.0.0", "Test Data", List.of("OpenGGF"),
                    "Data package", "s2", com.openggf.mods.ModApiVersion.CURRENT.toString(),
                    ModCatalogue.Kind.MUSIC, pin.size(), pin.sha256());
            PackInspectionCheck.verify(worker, data, listing, () -> awaitDeath(worker, "Inspection worker did not exit"));
        }
        Log.i(TAG, "Isolated Discover Vorbis validation and post-exit read passed");
        runGame(SessionPlan.Artifact.local(ModDocumentCheck.importData(app, data)));
        Log.i(TAG, "Data document import and play passed");
        checkHybrid(host, "creator.jar");
        if (checkAll) checkHybrid(host, "time-attack.jar");
    }

    private void checkHybrid(AndroidHost host, String file) throws Exception {
        Log.i(TAG, "Checking Android fixture " + file);
        Path hybrid = root.resolve(file);
        try (var fixture = getContext().getAssets().open(file)) {
            Files.copy(fixture, hybrid);
        } catch (java.io.FileNotFoundException absent) {
            if (requireHybrid) throw absent;
            Log.i(TAG, "Optional creator DEX fixture absent");
            return;
        }
        var artifact = SessionPlan.Artifact.local(hybrid);
        if (host.acceptsCreatorCode()) {
            runGame(artifact, requireHybrid && "creator.jar".equals(file));
            Log.i(TAG, "Creator DEX session passed");
        } else {
            // Bypass the normal menu gate in this test only. The service must independently refuse it.
            try (var game = new SessionClient(host.sessionLauncher(),
                    new SessionPlan(List.of(artifact), List.of(), true), null, null)) {
                long end = SystemClock.elapsedRealtime() + 30_000;
                while (game.state() == SessionClient.State.STARTING && SystemClock.elapsedRealtime() < end) {
                    SystemClock.sleep(10);
                }
                assertThat(game.state() == SessionClient.State.FAILED && game.acceptedFrames() == 0
                                && game.stage() == SessionClient.Stage.LOAD_PACKAGE,
                        "Creator DEX was not refused");
            }
            Log.i(TAG, "Creator DEX refusal passed");
        }
    }

    private void runGame(SessionPlan.Artifact packageFile) throws Exception {
        runGame(packageFile, false);
    }

    private void runGame(SessionPlan.Artifact packageFile, boolean bossRush) throws Exception {
        var launcher = new AndroidHost(null, app).sessionLauncher();
        var plan = new SessionPlan(List.of(packageFile), List.of(), true);
        long start = SystemClock.elapsedRealtime();
        var transfer = new FrameTransfer(launcher, 30);
        try (var game = new SessionClient(timing ? transfer : launcher, plan, new SessionProfiles(root), null)) {
            var frame = java.nio.ByteBuffer.allocateDirect(320 * 224 * 4);
            boolean visible = false;
            long first = 0, last = 0, pictures = 0;
            int total = timing ? 180 : 30;
            long[] intervals = new long[total];
            int samples = 0;
            while ((game.state() == SessionClient.State.STARTING || game.state() == SessionClient.State.PLAYING)
                    && SystemClock.elapsedRealtime() - start < 65_000) {
                if (game.copyLatest(frame)) {
                    long now = SystemClock.elapsedRealtimeNanos();
                    if (first == 0) first = now;
                    if (timing && pictures >= 30 && samples < intervals.length) intervals[samples++] = now - last;
                    last = now;
                    pictures++;
                    for (int i = 4; !visible && i < frame.limit(); i += 4) {
                        visible = frame.getInt(i) != frame.getInt(0);
                    }
                }
                if (game.acceptedFrames() >= total && visible) break;
                SystemClock.sleep(timing ? 1 : 10);
            }
            assertThat(game.acceptedFrames() >= total && visible, "Worker produced no game picture: "
                    + game.state() + " during " + game.stage() + ", frames " + game.acceptedFrames());
            Log.i(TAG, "Game frames " + game.acceptedFrames() + " in "
                    + (SystemClock.elapsedRealtime() - start) + "ms");
            if (timing) {
                assertThat(samples > 0, "No steady frame samples");
                java.util.Arrays.sort(intervals, 0, samples);
                Log.i(TAG, "Observed first_ms=" + (first / 1_000_000 - start)
                        + " pictures=" + pictures + " samples=" + samples
                        + " median_us=" + (intervals[samples / 2] / 1_000)
                        + " p95_us=" + (intervals[samples * 95 / 100] / 1_000));
            }
            if (bossRush) {
                CreatorSceneCheck.enterBossRush(game);
                Log.i(TAG, "Creator Boss Rush scene passed");
            }
            game.finish();
            long stop = SystemClock.elapsedRealtime() + 15_000;
            while (game.state() == SessionClient.State.SAVING && SystemClock.elapsedRealtime() < stop) {
                SystemClock.sleep(10);
            }
            assertThat(game.state() == SessionClient.State.FINISHED, "Save handshake failed: " + game.state());
            if (timing) Log.i(TAG, transfer.report());
        }
    }

    private void checkLaunches() throws Exception {
        var launcher = new AndroidHost(null, app).sessionLauncher();
        expectMainThreadRefusal(launcher);
        // Each launch is a separate process. Ending one never touches the other.
        var first = (IsolatedSessionLauncher.Transport) launcher.launch();
        var second = (IsolatedSessionLauncher.Transport) launcher.launch();
        try {
            assertThat(first.workerAlive() && second.workerAlive(), "Workers did not start");
            // The first worker waits for a payload that never comes. Closing ends it anyway,
            // and wakes a read blocked on its channel.
            var reader = CompletableFuture.supplyAsync(() -> {
                try {
                    return first.input().read();
                } catch (IOException closed) {
                    return -2;
                }
            });
            SystemClock.sleep(200);
            first.close();
            int read = reader.get(2, TimeUnit.SECONDS);
            assertThat(read == -1 || read == -2, "Blocked read survived close");
            awaitDeath(first, "Closed worker kept running");
            assertThat(second.workerAlive(), "Closing one session ended another");
            // End of input alone stops a worker, without the player's other controls.
            second.output().close();
            awaitDeath(second, "Worker outlived its closed channel");
            assertThat(second.input().read() == -1, "Expected EOF after worker exit");
        } finally {
            first.close();
            second.close();
        }
        // A fresh launch after both ended still starts cleanly.
        try (SessionTransport third = launcher.launch()) {
            assertThat(((IsolatedSessionLauncher.Transport) third).workerAlive(), "Relaunch failed");
        }
    }

    private void expectMainThreadRefusal(com.openggf.isolation.SessionLauncher launcher) {
        var refused = new boolean[1];
        runOnMainSync(() -> {
            try (SessionTransport ignored = launcher.launch()) {
                refused[0] = false;
            } catch (IllegalStateException expected) {
                refused[0] = true;
            } catch (IOException unexpected) {
                refused[0] = false;
            }
        });
        assertThat(refused[0], "Launch blocked the main thread");
    }

    private static void awaitDeath(IsolatedSessionLauncher.Transport transport, String problem) {
        long deadline = SystemClock.uptimeMillis() + DEATH_MS;
        while (transport.workerAlive()) {
            assertThat(SystemClock.uptimeMillis() < deadline, problem);
            SystemClock.sleep(20);
        }
    }

    private static void expectInvalid(byte[] dex) {
        try {
            DexClassNames.read(dex, true);
            throw new AssertionError("Malformed DEX accepted");
        } catch (IOException expected) {
            // Refused before ART sees the bytes.
        }
    }

    private static void expectSecurity(Runnable action, String problem) {
        try {
            action.run();
            throw new AssertionError(problem);
        } catch (SecurityException expected) {
            // Worker-only types refuse an ordinary process.
        }
    }

    private static void assertThat(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}
