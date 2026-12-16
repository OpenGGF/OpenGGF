package com.openggf.tools.challenge;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/** Acquisition rollback before a spawned JVM can join its host/hook ownership list. */
final class ChallengeProcessAcquisition {
    private ChallengeProcessAcquisition() {}

    /** Preserve the selected offscreen backend and isolate each worker's scratch files. */
    static void configureWorker(ProcessBuilder builder, Path directory) {
        builder.directory(directory.toFile());
        builder.command().add(1, "-Djava.io.tmpdir=" + directory.toAbsolutePath());
        if ("surfaceless-egl".equals(System.getProperty("openggf.headless.gl"))) {
            builder.command().add(1, "-Dopenggf.headless.gl=surfaceless-egl");
        }
        // No other host JVM options can configure a challenge worker.
        for (String key : new String[] {"JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"}) {
            builder.environment().remove(key);
        }
    }

    static ChallengeCleanup.Action<IOException> rollback(Process process, Path directory, Thread hook,
            ExecutorService executor, Closeable... streams) {
        var owners = new java.util.ArrayList<ChallengeCleanup.Action<IOException>>();
        owners.add(() -> {
            if (hook != null) {
                try { Runtime.getRuntime().removeShutdownHook(hook); }
                catch (IllegalStateException shutdownInProgress) { }
            }
        });
        owners.add(() -> reap(process));
        if (executor != null) owners.add(executor::shutdownNow);
        for (Closeable stream : streams) if (stream != null) owners.add(stream::close);
        owners.add(() -> {
            if (process.isAlive())
                throw new IOException("Acquired worker teardown pending: " + process.pid());
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        });
        return () -> ChallengeCleanup.closeAll(owners);
    }

    private static void reap(Process process) throws IOException {
        boolean interrupted = Thread.interrupted();
        try {
            process.destroyForcibly();
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500);
            while (process.isAlive() && System.nanoTime() < deadline) {
                try { process.waitFor(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS); }
                catch (InterruptedException failure) { interrupted = true; }
            }
            if (process.isAlive()) throw new IOException("Acquired worker did not terminate: " + process.pid());
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
