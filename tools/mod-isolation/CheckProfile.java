import com.openggf.desktop.DesktopSessionLauncher;
import com.openggf.isolation.SessionClient;
import com.openggf.isolation.SessionLauncher;
import com.openggf.isolation.SessionPlan;
import com.openggf.isolation.SessionProfiles;
import com.openggf.isolation.SessionTransport;
import com.openggf.mods.ModApiVersion;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exercise file and network denial plus save continuity in a real game worker.
 * Inputs: a staged installation and JDK 25. No cartridge, network peer or user file.
 * Origin: December 2026 isolated-session release checks. Never packaged with the player.
 */
public final class CheckProfile {
    private static final String MANIFEST = """
            formatVersion: 1
            id: session-probe
            name: Session probe
            version: %s
            authors: [OpenGGF]
            description: Disposable session qualification fixture
            engineApiRange: "%s"
            type: patch
            baseGame: s2
            entrypoint: fixture.SessionProbe
            dependencies: []
            audioOverrides: {}
            artOverrides: {}
            """;

    // Exercise the same bounded storage contract a creator uses at registration.
    private static final String FIXTURE = """
            package fixture;

            import com.openggf.mods.code.GgfMod;
            import com.openggf.mods.code.ModContext;
            import java.io.IOException;
            import java.net.*;
            import java.nio.file.*;

            public final class SessionProbe implements GgfMod {
                @Override public void register(ModContext context) {
                    Path file = Path.of(URI.create("%s"));
                    try (var ignored = Files.newInputStream(file)) {
                        throw new IllegalStateException("Player file visible");
                    } catch (IOException | SecurityException denied) { /* expected */ }
                    try (var ignored = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                        throw new IllegalStateException("Worker could listen");
                    } catch (IOException | SecurityException denied) { /* expected */ }
                    var storage = context.storage();
                    String slot = "session-probe.bin";
                    byte[] prior = storage.readBytes(slot).orElse(new byte[1]);
                    if (!storage.writeBytes(slot, new byte[] { (byte) (prior[0] + 1) })) {
                        throw new IllegalStateException("Session save unavailable");
                    }
                }
            }
            """;

    static Path pack(Path directory, Path marker, String version) throws Exception {
        Path source = directory.resolve("SessionProbe.java");
        Files.writeString(source, FIXTURE.formatted(marker.toUri().toASCIIString()));
        int result = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "--release", "25", "-proc:none", "-d", directory.toString(), source.toString());
        if (result != 0) throw new IllegalStateException("Cannot compile qualification fixture");
        Path jar = directory.resolve("session-probe.jar");
        try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            zip.putNextEntry(new ZipEntry("META-INF/openggf-mod.yaml"));
            zip.write(MANIFEST.formatted(version, ModApiVersion.CURRENT).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("fixture/SessionProbe.class"));
            Files.copy(directory.resolve("fixture/SessionProbe.class"), zip);
            zip.closeEntry();
        }
        return jar;
    }

    static void visit(SessionLauncher launcher, SessionPlan plan, SessionProfiles profiles) throws Exception {
        try (var player = new SessionClient(launcher, plan, profiles, null)) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(75);
            while ((player.state() == SessionClient.State.STARTING || player.state() == SessionClient.State.PLAYING)
                    && player.acceptedFrames() < 15 && System.nanoTime() < deadline) Thread.sleep(5);
            if (player.acceptedFrames() < 15) {
                throw new AssertionError("Game failed at " + player.stage() + " (" + player.state() + ")");
            }
            player.finish();
            while (player.state() == SessionClient.State.SAVING && System.nanoTime() < deadline) Thread.sleep(5);
            var expected = profiles == null ? SessionClient.State.CANCELLED : SessionClient.State.FINISHED;
            if (player.state() != expected) throw new AssertionError("Unexpected stop: " + player.state());
        }
    }

    /**
     * Diagnostic run for the generated fixture only. The production player never
     * forwards worker stderr. Use the same installed supervisor and an empty
     * profile, and cap both what we retain and what reaches the CI log.
     */
    private static void diagnose(SessionPlan fixture, SessionProfiles profiles) throws Exception {
        Path image = Path.of(DesktopSessionLauncher.class.getProtectionDomain()
                .getCodeSource().getLocation().toURI()).toRealPath();
        Path install = image.getParent().resolve("isolation");
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        boolean linux = os.startsWith("linux");
        Path runtime = install.resolve(os.startsWith("mac") ? "OpenGGFWorker.app/Contents/runtime" : "runtime");
        Path supervisor = install.resolve(os.startsWith("windows") ? "openggf-isolate.exe" : "openggf-isolate");
        var command = linux
                ? List.of("/usr/bin/python3", "-I", supervisor.toString(), runtime.toString())
                : List.of(supervisor.toString(), runtime.toString());
        var builder = new ProcessBuilder(command).directory(install.toFile());
        var allow = Set.of("HOME", "USER", "XDG_RUNTIME_DIR", "DBUS_SESSION_BUS_ADDRESS", "SYSTEMROOT",
                "WINDIR", "TEMP", "TMP", "LOCALAPPDATA", "USERPROFILE", "TMPDIR");
        builder.environment().keySet().removeIf(key -> !allow.contains(key.toUpperCase(Locale.ROOT)));
        if (linux) builder.environment().put("PATH", "/usr/bin:/bin");
        Process process = builder.start();
        var drain = Thread.ofPlatform().daemon().start(() -> {
            try (var errors = process.getErrorStream()) {
                String sample = new String(errors.readNBytes(64 * 1024), StandardCharsets.UTF_8);
                var lines = sample.lines().filter(line -> !line.isBlank()).toList();
                lines.stream().skip(Math.max(0, lines.size() - 120)).forEach(line ->
                        System.err.println("fixture | " + line.substring(0, Math.min(300, line.length()))
                                .replaceAll("[^ -~]", " ").replace("::", ": ").replace("##", "# ")));
                errors.transferTo(OutputStream.nullOutputStream());
            } catch (IOException closed) {
                System.err.println("Fixture diagnostic stream closed");
            }
        });
        try {
            visit(() -> new SessionTransport() {
                @Override public InputStream input() { return process.getInputStream(); }
                @Override public OutputStream output() { return process.getOutputStream(); }
                @Override public void close() {
                    // Let the supervisor finish relaying a failed startup before stopping it.
                    try {
                        if (process.waitFor(2, TimeUnit.SECONDS)) return;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    process.toHandle().destroyForcibly();
                }
            }, fixture, profiles);
        } finally {
            if (!process.waitFor(3, TimeUnit.SECONDS)) process.toHandle().destroyForcibly();
            drain.join(3000);
            if (!process.isAlive()) System.err.println("Fixture supervisor exit " + process.exitValue());
        }
    }

    public static void main(String[] args) throws Exception {
        var launcher = DesktopSessionLauncher.installed();
        if (launcher == null) throw new IllegalStateException("Missing installed restricted runtime");
        Path root = Files.createTempDirectory("check-profile-");
        try {
            // Positive controls. Check only a disposable file and a local ephemeral port.
            Path marker = Files.writeString(root.resolve("player-only"), "probe");
            if (!"probe".equals(Files.readString(marker))) throw new AssertionError("File control failed");
            try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                if (!socket.isBound()) throw new AssertionError("Loopback control failed");
            }
            var plan = new SessionPlan(List.of(SessionPlan.Artifact.local(pack(root, marker, "1.0.0"))), List.of(), true);
            var profiles = new SessionProfiles(root);
            if (Arrays.equals(args, new String[]{"--diagnose"})) {
                diagnose(plan, profiles);
                return;
            }
            Path slot = root.resolve("isolated-profiles").resolve(plan.profile() + ".bin");
            visit(launcher, plan, profiles);
            byte[] first = Files.readAllBytes(slot);
            if (first.length == 0) throw new AssertionError("Missing initial save");
            visit(launcher, plan, null);
            if (!Arrays.equals(first, Files.readAllBytes(slot))) throw new AssertionError("Trial persisted a save");
            visit(launcher, plan, profiles);
            if (Arrays.equals(first, Files.readAllBytes(slot))) throw new AssertionError("No progress on resume");
            System.out.println("PASS file and loopback denied, normal save, disposable trial, resumed save");
        } finally {
            try (var files = Files.walk(root)) {
                for (var path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
