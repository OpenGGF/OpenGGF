package com.openggf.game.workshop;

import com.openggf.platform.StorageLocations;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Device-local copies. Only an explicit save to an existing library entry may replace a file. */
public final class CharacterLibrary {
    public record Entry(UUID id, CharacterRecipe design) {
        public Entry { Objects.requireNonNull(id); Objects.requireNonNull(design); }
    }

    public record Listing(List<Entry> entries, int unreadable) {
        public Listing { entries = List.copyOf(entries); }
    }

    private final Path directory;

    public CharacterLibrary(StorageLocations storage) {
        directory = storage.machineState().resolve("characters").toAbsolutePath().normalize();
    }

    public Listing list() throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return new Listing(List.of(), 0);
        checkFolder(directory);
        var entries = new ArrayList<Entry>();
        int unreadable = 0;
        try (DirectoryStream<Path> paths = Files.newDirectoryStream(directory, "*" + CharacterFile.EXTENSION)) {
            for (var file : paths) {
                String name = file.getFileName().toString();
                try {
                    UUID id = UUID.fromString(name.substring(0, name.length() - CharacterFile.EXTENSION.length()));
                    if (path(id).equals(file)) entries.add(new Entry(id, CharacterFile.read(file)));
                } catch (IllegalArgumentException | IOException badEntry) {
                    // A broken local file must neither hide the others nor be overwritten on the next save.
                    unreadable++;
                }
            }
        } catch (DirectoryIteratorException failed) {
            throw failed.getCause();
        }
        entries.sort(Comparator.comparing((Entry entry) -> entry.design().name(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Entry::id));
        return new Listing(entries, unreadable);
    }

    public Entry save(CharacterRecipe design) throws IOException {
        byte[] bytes = CharacterFile.encode(design);
        Files.createDirectories(directory);
        checkFolder(directory);
        Entry entry = new Entry(UUID.randomUUID(), design);
        publish(path(entry.id()), bytes, false);
        return entry;
    }

    public Entry save(Entry previous, CharacterRecipe design) throws IOException {
        Path file = current(previous);
        publish(file, CharacterFile.encode(design), true);
        return new Entry(previous.id(), design);
    }

    public Entry rename(Entry entry, String name) throws IOException {
        return save(entry, entry.design().renamed(name));
    }

    public Entry copy(Entry source, String name) throws IOException {
        return save(source.design().renamed(name));
    }

    public void delete(Entry entry) throws IOException {
        Files.delete(current(entry));
    }

    /** Import never retains the foreign path. Editing later can only target the new local identity. */
    public Entry importFile(Path source) throws IOException {
        return save(CharacterFile.read(source));
    }

    /** The user chooses the folder. Every export gets a fresh name independent of the design's display name. */
    public Path exportFile(CharacterRecipe design, Path folder) throws IOException {
        Path target = folder.toAbsolutePath().normalize();
        checkFolder(target);
        Path file = target.resolve("character-" + UUID.randomUUID() + CharacterFile.EXTENSION);
        publish(file, CharacterFile.encode(design), false);
        return file;
    }

    private Path path(UUID id) {
        return directory.resolve(id + CharacterFile.EXTENSION);
    }

    private Path current(Entry entry) throws IOException {
        checkFolder(directory);
        Path target = path(entry.id());
        if (!CharacterFile.read(target).equals(entry.design())) throw new IOException("Character changed since selection");
        return target;
    }

    private static void checkFolder(Path folder) throws IOException {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unavailable character folder");
    }

    private static void publish(Path file, byte[] bytes, boolean replace) throws IOException {
        Path staged = Files.createTempFile(file.getParent(), ".character-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(staged, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                var buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            // Reject media without atomic rename. Only editing an existing private entry may replace a file.
            if (replace) {
                Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } else {
                if (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Destination already exists");
                Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
