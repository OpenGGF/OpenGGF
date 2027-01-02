package com.openggf.game.achievements;

import com.openggf.game.GameId;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;

/** Local, additive progress. The save slots and their rewindable game state never own this file. */
final class AchievementFile {
    private static final String HEADER = "OpenGGF achievements 1";
    private final Path path;

    AchievementFile(Path directory) {
        path = directory.resolve("achievements.txt");
    }

    static String key(GameId game, Achievement award) {
        return game.code() + "." + award.key;
    }

    Set<String> read() throws IOException {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return Set.of();
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 16384) {
            throw new IOException("Cannot read the local achievement file");
        }
        var lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !HEADER.equals(lines.getFirst())) throw new IOException("Unknown achievement format");
        var earned = new HashSet<String>();
        for (int i = 1; i < lines.size(); i++) {
            String key = lines.get(i);
            if (!key.matches("[a-z0-9_-]+\\.[a-z0-9_-]+")) throw new IOException("Invalid achievement key");
            earned.add(key);
        }
        return earned;
    }

    void save(Set<String> snapshot) throws IOException {
        Files.createDirectories(path.getParent());
        // Keep valid keys from a newer build or another session, even if this build cannot display them.
        var keys = new java.util.TreeSet<>(read());
        keys.addAll(snapshot);
        Path temp = Files.createTempFile(path.getParent(), ".achievements-", ".tmp");
        try {
            Files.writeString(temp, HEADER + "\n" + String.join("\n", keys) + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
