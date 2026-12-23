package com.openggf.isolation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/** Host-side opaque saves. Neither component of the filename comes from a worker. */
public final class SessionProfiles {
    private static final int MAX_PROFILES = 128;
    private final Path directory;

    public SessionProfiles(Path applicationFiles) {
        directory = Objects.requireNonNull(applicationFiles).toAbsolutePath().normalize().resolve("isolated-profiles");
    }

    private Path slot(String profile) throws IOException {
        if (!profile.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid save profile");
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid profile directory");
        return directory.resolve(profile + ".bin");
    }

    byte[] load(String profile) throws IOException {
        Path file = slot(profile);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return new byte[0];
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe save");
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(SessionWire.MAX_SAVE + 1);
            SessionWire.bounded(bytes.length, 0, SessionWire.MAX_SAVE);
            return bytes;
        }
    }

    byte[] begin(String profile) throws IOException {
        requireRoom(slot(profile));
        return load(profile);
    }

    private void requireRoom(Path file) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            try (var entries = Files.list(directory)) {
                if (entries.limit(MAX_PROFILES).count() == MAX_PROFILES) throw new IOException("Save quota reached");
            }
        } else if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Unsafe save");
        }
    }

    void commit(String profile, byte[] bytes) throws IOException {
        SessionWire.bounded(bytes.length, 0, SessionWire.MAX_SAVE);
        Path file = slot(profile);
        requireRoom(file);
        Path staging = Files.createTempFile(directory, ".saving-", ".tmp");
        try {
            Files.write(staging, bytes, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            Files.move(staging, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    record Slot(String profile, long modified) { }

    void carryOver(String source, String target) throws IOException {
        if (source.equals(target) || !Files.notExists(slot(target), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Choose a fresh destination");
        }
        byte[] bytes = load(source);
        if (bytes.length == 0) throw new IOException("Source save unavailable");
        commit(target, bytes);
    }

    java.util.List<Slot> list() throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return java.util.List.of();
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid profile directory");
        var result = new java.util.ArrayList<Slot>();
        try (var paths = Files.list(directory)) {
            var entries = paths.limit(MAX_PROFILES * 2).iterator();
            while (entries.hasNext()) {
                Path path = entries.next();
                var name = path.getFileName().toString();
                if (name.matches("[0-9a-f]{64}[.]bin") && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    result.add(new Slot(name.substring(0, 64),
                            Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toMillis()));
                }
            }
        }
        result.sort(java.util.Comparator.comparingLong(Slot::modified).reversed());
        return java.util.List.copyOf(result);
    }

    /** Explicit reset after a failed load. Never interpret the contents on the host. */
    public void reset(String profile) throws IOException {
        Files.deleteIfExists(slot(profile));
    }
}
