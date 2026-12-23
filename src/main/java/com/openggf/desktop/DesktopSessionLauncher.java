package com.openggf.desktop;

import com.openggf.isolation.SessionLauncher;
import com.openggf.isolation.SessionTransport;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Resolve only the installed native supervisor. No shell, current-directory discovery, or plain JVM fallback. */
public final class DesktopSessionLauncher implements SessionLauncher {
    private final Path launcher;
    private final Path runtime;
    private final boolean linux;

    private DesktopSessionLauncher(Path launcher, Path runtime, boolean linux) {
        this.launcher = launcher;
        this.runtime = runtime;
        this.linux = linux;
    }

    public static SessionLauncher installed() {
        // Code selection cannot be redirected by a package search-path setting.
        try {
            Path binary;
            if (System.getProperty("org.graalvm.nativeimage.imagecode") != null) {
                String command = DesktopProcess.command();
                if (command.isEmpty()) return null;
                binary = Path.of(command);
            } else {
                var source = DesktopSessionLauncher.class.getProtectionDomain().getCodeSource();
                if (source == null || source.getLocation() == null) return null;
                binary = Path.of(source.getLocation().toURI());
            }
            return at(binary.toRealPath().getParent());
        } catch (IOException | java.net.URISyntaxException | IllegalArgumentException | SecurityException invalid) {
            return null;
        }
    }

    static DesktopSessionLauncher at(Path install) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean linux = os.startsWith("linux");
        boolean windows = os.startsWith("windows");
        boolean mac = os.startsWith("mac");
        if (!linux && !windows && !mac) return null;
        Path directory = install.toAbsolutePath().normalize().resolve("isolation");
        Path launcher = directory.resolve(windows ? "openggf-isolate.exe" : "openggf-isolate");
        Path runtime = directory.resolve(mac ? "OpenGGFWorker.app/Contents/runtime" : "runtime");
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || (!linux && !qualified(directory))
                || !Files.isRegularFile(launcher, LinkOption.NOFOLLOW_LINKS)
                || !Files.isExecutable(launcher)
                || !Files.isDirectory(runtime, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(runtime.resolve("lib/openggf-worker.jar"), LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        return new DesktopSessionLauncher(launcher, runtime, linux);
    }

    // An installation constraint. The supervisor independently enforces the OS sandbox on every launch.
    private static boolean qualified(Path directory) {
        Path tier = directory.resolve("isolation-tier.txt");
        if (!Files.isRegularFile(tier, LinkOption.NOFOLLOW_LINKS)) return false;
        try (var in = Files.newInputStream(tier, LinkOption.NOFOLLOW_LINKS)) {
            byte[] marker = "tier=release\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            return java.util.Arrays.equals(marker, in.readNBytes(marker.length));
        } catch (IOException unavailable) {
            return false;
        }
    }

    @Override public SessionTransport launch() throws IOException {
        List<String> command = linux
                ? List.of("/usr/bin/python3", "-I", launcher.toString(), runtime.toString())
                : List.of(launcher.toString(), runtime.toString());
        var builder = new ProcessBuilder(command);
        builder.directory(launcher.getParent().toFile());
        // The supervisor needs user-manager access. It removes the remaining environment before exec.
        var allow = Set.of("HOME", "USER", "XDG_RUNTIME_DIR", "DBUS_SESSION_BUS_ADDRESS", "SYSTEMROOT",
                "WINDIR", "TEMP", "TMP", "LOCALAPPDATA", "USERPROFILE", "TMPDIR");
        builder.environment().keySet().removeIf(key -> !allow.contains(key.toUpperCase(Locale.ROOT)));
        if (linux) builder.environment().put("PATH", "/usr/bin:/bin");
        // Child diagnostics are entirely untrusted. Never relay them to a terminal or an unbounded log.
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        return new ProcessTransport(builder.start());
    }

    private static final class ProcessTransport implements SessionTransport {
        private final Process process;
        private final AtomicBoolean closed = new AtomicBoolean();

        private final Thread stop = new Thread(this::close, "isolated-game-stop");

        private ProcessTransport(Process process) {
            this.process = process;
            try {
                Runtime.getRuntime().addShutdownHook(stop);
            } catch (IllegalStateException | SecurityException unavailable) {
                process.toHandle().destroy();
                throw unavailable;
            }
        }
        @Override public InputStream input() { return process.getInputStream(); }
        @Override public OutputStream output() { return process.getOutputStream(); }

        @Override public void close() {
            if (!closed.compareAndSet(false, true)) return;
            if (Thread.currentThread() != stop) {
                try { Runtime.getRuntime().removeShutdownHook(stop); }
                catch (IllegalStateException exiting) { /* The hook is already scheduled. */ }
            }
            // Process.destroy also closes buffered pipes and can wait on a writer. Signal by handle first.
            var handle = process.toHandle();
            handle.destroy();
            try {
                if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) handle.destroyForcibly();
            } catch (InterruptedException interrupted) {
                handle.destroyForcibly();
                Thread.currentThread().interrupt();
            }
            try { input().close(); } catch (IOException ignored) { }
            try { output().close(); } catch (IOException ignored) { }
        }
    }
}
