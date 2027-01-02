package com.openggf.desktop.update;

import com.openggf.platform.AppUpdates.Mode;
import com.openggf.platform.AppUpdates.Step;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static com.openggf.desktop.update.DesktopPackage.*;
import static com.openggf.desktop.update.TestReleaseFeed.*;
import static org.junit.jupiter.api.Assertions.*;

class TestDesktopUpdates {
    private static final ReleaseVersion CURRENT = ReleaseVersion.parse("0.9.20270102");
    @TempDir Path root;
    private final AtomicInteger requests = new AtomicInteger();
    private Installation install;

    private DesktopUpdates launch(String version) throws IOException {
        return launch(version, version);
    }

    private DesktopUpdates launch(String version, String build) throws IOException {
        install = new Installation(JAR, root.toRealPath());
        Files.writeString(install.program(), "original");
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, "com.openggf.JarLauncher");
        var bytes = new ByteArrayOutputStream();
        try (var jar = new JarOutputStream(bytes, manifest)) {
            jar.putNextEntry(new JarEntry("com/openggf/JarLauncher.class"));
            jar.write(1);
            jar.putNextEntry(new JarEntry("com/openggf/desktop/update/UpdateInstaller.class"));
            jar.write(1);
            jar.putNextEntry(new JarEntry("version.properties"));
            jar.write(("app.version=" + build + "\napp.commit=abcdef123\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        byte[] data = bytes.toByteArray();
        return new DesktopUpdates(install, CURRENT, new ReleaseFeed(uri -> {
            requests.incrementAndGet();
            return reply(uri, uri.equals(ReleaseFeed.INDEX) ? index(release(version, JAR, data)) : data);
        }));
    }

    @Test void freshLaunchChecksOnceAndWaitsForConsentThenCanCancel() throws Exception {
        try (var app = launch("0.9.20270103")) {
            await(app, Step.AVAILABLE);
            assertEquals(Mode.ASK, app.status().mode());
            assertTrue(app.takeNotice());
            assertFalse(app.takeNotice());
            assertEquals(1, requests.get());
            app.download();
            app.download();
            await(app, Step.READY);
            assertEquals(100, app.status().percent());
            assertEquals(2, requests.get());
            app.cancel();
            assertEquals(Step.AVAILABLE, app.status().step());
            app.cleanExit();
        }
        assertEquals("original", Files.readString(install.program()));
        assertFalse(UpdateInstaller.lastInstallFailed(UpdateInstaller.home(install)));
        assertNoJob();
    }

    private void assertNoJob() throws IOException {
        try (var jobs = Files.newDirectoryStream(UpdateInstaller.home(install), "job-*")) {
            assertFalse(jobs.iterator().hasNext(), "Cancelled or rejected update left a staged package");
        }
    }

    @Test void matchingDownloadDigestDoesNotAcceptAJarBuiltForAnotherVersion() throws Exception {
        try (var app = launch("0.9.20270103", "0.9.20270101")) {
            await(app, Step.AVAILABLE);
            app.download();
            await(app, Step.INVALID);
            app.cleanExit();
        }
        assertNoJob();
        assertEquals("original", Files.readString(install.program()));
    }

    @Test void aNewLaunchReclaimsOnlyAbandonedUpdateFiles() throws Exception {
        var folder = new Installation(JAR, root.toRealPath());
        var cache = UpdateInstaller.home(folder);
        Files.writeString(cache.resolve("mode"), Mode.MANUAL.name());
        var partial = Files.createDirectory(cache.resolve("job-1"));
        var staged = Files.createDirectories(cache.resolve("job-2/package"));
        var local = Files.createDirectories(cache.resolve("job-3/package"));
        Files.writeString(partial.resolve("download"), "partial download");
        Files.writeString(staged.resolve(JAR.program), "ready before the game was killed");
        Files.writeString(local.resolve("notes.txt"), "keep this");
        try (var app = launch("0.9.20270103")) {
            assertEquals(Step.IDLE, app.status().step());
        }
        assertFalse(Files.exists(partial));
        assertFalse(Files.exists(staged.getParent()));
        assertEquals("keep this", Files.readString(local.resolve("notes.txt")));
        assertEquals(0, requests.get());
    }

    @Test void changedStageIsNeverStarted() throws Exception {
        try (var app = launch("0.9.20270103")) {
            await(app, Step.AVAILABLE);
            app.download();
            await(app, Step.READY);
            try (var jobs = Files.newDirectoryStream(UpdateInstaller.home(install), "job-*")) {
                Files.writeString(jobs.iterator().next().resolve("package").resolve(JAR.program), "tampered");
            }
            app.cleanExit();
            assertEquals(Step.FAILED, app.status().step());
        }
        assertTrue(UpdateInstaller.lastInstallFailed(UpdateInstaller.home(install)));
        assertEquals("original", Files.readString(install.program()));
    }

    @Test void quittingDuringDownloadInterruptsTheWorkerAndDisposesOfItsFiles() throws Exception {
        var entered = new CountDownLatch(1);
        var row = release("0.9.20270103", JAR, new byte[]{1});
        install = new Installation(JAR, root.toRealPath());
        Files.writeString(install.program(), "original");
        var feed = new ReleaseFeed(uri -> {
            if (uri.equals(ReleaseFeed.INDEX)) return reply(uri, index(row));
            entered.countDown();
            try {
                new CountDownLatch(1).await(10, TimeUnit.SECONDS);
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
            }
            throw new InterruptedIOException();
        });
        try (var app = new DesktopUpdates(install, CURRENT, feed)) {
            await(app, Step.AVAILABLE);
            app.download();
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            app.cleanExit();
        }
        assertNoJob();
        assertEquals("original", Files.readString(install.program()));
    }

    @Test void preferencesSurviveAndAChangeOfModApiLineAlwaysAsks() throws Exception {
        try (var app = launch("0.9.20270102")) {
            await(app, Step.CURRENT);
            app.setMode(Mode.MANUAL);
        }
        try (var app = launch("0.9.20270103")) {
            assertEquals(Mode.MANUAL, app.status().mode());
            assertEquals(Step.IDLE, app.status().step());
            assertEquals(1, requests.get());
            app.check();
            await(app, Step.AVAILABLE);
            app.setMode(Mode.AUTOMATIC);
            assertEquals(2, requests.get());
        }
        try (var app = launch("0.10.20270103")) {
            await(app, Step.AVAILABLE);
            assertTrue(app.status().newLine());
            assertEquals(3, requests.get());
        }
        try (var app = launch("0.9.20270102.1")) {
            await(app, Step.READY);
            assertEquals(5, requests.get());
            // Simulate an error exit after the game staged an automatic update.
        }
        assertEquals("original", Files.readString(install.program()));
        assertFalse(UpdateInstaller.lastInstallFailed(UpdateInstaller.home(install)));
    }

    @Test void interruptedCheckCannotChangeAPlayerDecision() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), finished = new CountDownLatch(1);
        var feed = new ReleaseFeed(uri -> {
            entered.countDown();
            try {
                if (!new CountDownLatch(1).await(10, TimeUnit.SECONDS)) throw new IOException("timeout");
            } catch (InterruptedException cancelled) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            } finally {
                finished.countDown();
            }
            throw new IOException();
        });
        try (var app = new DesktopUpdates(new Installation(JAR, root.toRealPath()), CURRENT, feed)) {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            app.cancel();
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            assertEquals(Step.IDLE, app.status().step());
        }
    }

    @Test void offlineIsNonfatalAndAPreviousInstallFailureDoesNotLoop() throws Exception {
        var folder = new Installation(JAR, root.toRealPath());
        try (var app = new DesktopUpdates(folder, CURRENT, new ReleaseFeed(uri -> { throw new IOException("offline"); }))) {
            await(app, Step.OFFLINE);
            assertFalse(app.takeNotice());
        }
        var cache = UpdateInstaller.home(folder);
        Files.writeString(cache.resolve("incomplete"), "0.9.20270103");
        var waiting = Files.createDirectories(cache.resolve("job-4/package")).resolve(JAR.program);
        Files.writeString(waiting, "waiting for the original process to close");
        try (var app = launch("0.9.20270103")) {
            assertEquals(Step.FAILED, app.status().step());
            assertTrue(app.takeNotice());
            assertEquals(0, requests.get());
            app.check();
            await(app, Step.AVAILABLE);
            assertFalse(UpdateInstaller.lastInstallFailed(UpdateInstaller.home(folder)));
            assertTrue(Files.isRegularFile(waiting), "Never reclaim a job from a pending handoff");
        }
    }

    private static void await(DesktopUpdates app, Step step) throws InterruptedException {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (app.status().step() != step && System.nanoTime() < limit) TimeUnit.MILLISECONDS.sleep(5);
        assertEquals(step, app.status().step());
    }
}
