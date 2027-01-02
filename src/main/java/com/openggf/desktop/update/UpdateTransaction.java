package com.openggf.desktop.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;

import static com.openggf.desktop.update.UpdateFiles.resolve;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.COPY_ATTRIBUTES;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** One update, after the game has exited. The previous package stays runnable on its own. */
record UpdateTransaction(DesktopPackage.Installation install, Path staged,
                         Map<String, String> before, Map<String, String> after) {
    @FunctionalInterface
    interface Replace {
        void apply(Path from, Path to) throws IOException;
    }

    void checkDestinations() throws IOException {
        for (String name : after.keySet()) {
            Path path = resolve(install.root(), name);
            if (!before.containsKey(name) && !Files.notExists(path, NOFOLLOW_LINKS))
                throw new IOException("New package would replace a local file: " + name);
        }
    }

    void install(Path cache, Replace replace) throws IOException {
        if (before.equals(after)) return; // A repeated offer must not rotate away the last different version.
        checkDestinations();
        Path backup = cache.resolve("previous");
        Path copy = Files.createTempDirectory(cache, "backup-");
        try {
            for (var name : before.keySet()) copy(install.root(), copy, name, before.get(name));
            if (install.kind() == DesktopPackage.JAR)
                Files.writeString(copy.resolve(UpdateFiles.INVENTORY), before.get(install.kind().program));
            if (Files.exists(backup, NOFOLLOW_LINKS)) removePrevious(backup);
            Files.move(copy, backup, ATOMIC_MOVE);
        } finally {
            if (Files.exists(copy, NOFOLLOW_LINKS)) UpdateFiles.discard(copy);
        }

        var order = new LinkedHashSet<>(after.keySet());
        order.addAll(before.keySet());
        // Replace the program and its inventory last. Every replacement is a rename on the same volume.
        order.remove(install.kind().program);
        order.add(install.kind().program);
        if (order.remove(UpdateFiles.INVENTORY)) order.add(UpdateFiles.INVENTORY);
        var applied = new ArrayList<String>();
        try {
            for (String name : order) {
                String expected = before.get(name);
                String incoming = after.get(name);
                if (Objects.equals(expected, incoming)) continue;
                Path target = resolve(install.root(), name);
                if (expected == null ? !Files.notExists(target, NOFOLLOW_LINKS)
                        : !expected.equals(UpdateFiles.hash(target)))
                    throw new IOException("Installation changed while updating");
                if (incoming == null) Files.delete(target);
                else replace.apply(resolve(staged, name), target);
                applied.add(name);
            }
            if (!UpdateFiles.verified(install.root(), install.kind()).equals(after))
                throw new IOException("Installed files do not match the update");
        } catch (IOException | SecurityException failure) {
            for (String name : applied.reversed()) {
                try {
                    Path target = resolve(install.root(), name);
                    if (before.containsKey(name)) replace(resolve(backup, name), target);
                    else Files.delete(target);
                } catch (IOException | SecurityException recovery) {
                    failure.addSuppressed(recovery);
                }
            }
            throw failure;
        }
    }

    private static void copy(Path root, Path copy, String name, String expected) throws IOException {
        Path saved = copy.resolve(name);
        Files.createDirectories(saved.getParent());
        Files.copy(resolve(root, name), saved, NOFOLLOW_LINKS, COPY_ATTRIBUTES);
        if (!UpdateFiles.hash(saved).equals(expected)) throw new IOException("Cannot verify backup");
    }

    static void replace(Path source, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Path sibling = Files.createTempFile(target.getParent(), ".openggf-", ".tmp");
        try {
            Files.copy(source, sibling, COPY_ATTRIBUTES, NOFOLLOW_LINKS, REPLACE_EXISTING);
            Files.move(sibling, target, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(sibling);
        }
    }

    /** Do not rotate a backup someone has edited or used to store their own files. */
    private void removePrevious(Path backup) throws IOException {
        if (!Files.isDirectory(backup, NOFOLLOW_LINKS)) throw new IOException("Unexpected backup location");
        var files = UpdateFiles.verified(backup, install.kind());
        if (install.kind() == DesktopPackage.JAR) {
            Path receipt = resolve(backup, UpdateFiles.INVENTORY);
            String hash = files.get(install.kind().program);
            if (Files.size(receipt) != 64 || !Files.readString(receipt).equals(hash))
                throw new IOException("Previous JAR was modified");
            files = Map.of(install.kind().program, hash, UpdateFiles.INVENTORY, UpdateFiles.hash(receipt));
        }
        UpdateFiles.exactContents(backup, files);
        UpdateFiles.discard(backup);
    }
}
