package com.openggf.integration.presence;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;

/** Keeps desktop presence out of automated tests and linked development checkouts. */
public final class PresenceRunPolicy {
    private PresenceRunPolicy() {
    }

    public static boolean allowsPublishing() {
        // JUnit is only on the test classpath, including IDE runs without Surefire.
        if (PresenceRunPolicy.class.getResource("/org/junit/jupiter/api/Test.class") != null
                || System.getProperty("surefire.test.class.path") != null) {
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
