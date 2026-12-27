package com.openggf.integration.presence;

import com.openggf.platform.HostWindow;
import com.openggf.platform.PlatformRuntime;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.List;
import java.util.function.Function;

/** Keeps desktop presence out of automated tests and linked development checkouts. */
public final class PresenceRunPolicy {
    private static final List<String> AUTOMATION_MARKERS = List.of(
            "CI", "AI_AGENT", "CLAUDECODE", "CODEX_CI", "CODEX_SESSION_ID", "CODEX_THREAD_ID");

    private PresenceRunPolicy() {
    }

    public static boolean allowsPublishing() {
        // JUnit is only on the test classpath, including IDE runs without Surefire.
        if (PresenceRunPolicy.class.getResource("/org/junit/jupiter/api/Test.class") != null
                || !allowsPublishing(System::getenv, System::getProperty, PlatformRuntime.window())) {
            return false;
        }
        if (isLinkedWorktree(Path.of("").toAbsolutePath())) {
            return false;
        }
        // A jar or classes directory can be launched from outside its checkout.
        CodeSource source = PresenceRunPolicy.class.getProtectionDomain().getCodeSource();
        if (source != null && "file".equals(source.getLocation().getProtocol())) {
            try {
                return !isLinkedWorktree(Path.of(source.getLocation().toURI()));
            } catch (URISyntaxException | IllegalArgumentException e) {
                return false;
            }
        }
        return ProcessHandle.current().info().command()
                .map(Path::of)
                .map(path -> !isLinkedWorktree(path))
                .orElse(true);
    }

    static boolean allowsPublishing(Function<String, String> environment, Function<String, String> property,
                                    HostWindow window) {
        if (property.apply("surefire.test.class.path") != null || property.apply("openggf.headless.gl") != null
                || isOff(environment.apply("OPENGGF_DISCORD_PRESENCE"))
                || isOff(property.apply("openggf.discord.presence"))) {
            return false;
        }
        for (String marker : AUTOMATION_MARKERS) {
            String value = environment.apply(marker);
            if (value != null && !value.isBlank() && !isOff(value)) {
                return false;
            }
        }
        return window != null && window.visibleOnDisplay();
    }

    private static boolean isOff(String value) {
        if (value == null) return false;
        String trimmed = value.strip();
        return "off".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed) || "0".equals(trimmed);
    }

    static boolean isLinkedWorktree(Path path) {
        for (Path directory = path; directory != null; directory = directory.getParent()) {
            Path marker = directory.resolve(".git");
            if (Files.isDirectory(marker)) {
                return false;
            }
            if (Files.isRegularFile(marker)) {
                try {
                    String gitFile = Files.readString(marker).strip();
                    String prefix = "gitdir: ";
                    if (gitFile.startsWith(prefix) && gitFile.length() > prefix.length()) {
                        Path gitDir = directory.resolve(gitFile.substring(prefix.length()));
                        return Files.isRegularFile(gitDir.resolve("commondir"));
                    }
                } catch (IOException | IllegalArgumentException e) {
                    // An unreadable Git pointer cannot rule out a linked checkout.
                    return true;
                }
            }
        }
        return false;
    }
}
