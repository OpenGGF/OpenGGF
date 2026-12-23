package com.openggf.isolation;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Private game state only. Restore inside a fresh worker, before loading any creator classes. */
final class WorkerSaves {
    private WorkerSaves() { }
    private static final int MAX_FILES = 256;
    private static final int MAX_COMPONENTS = 8;
    private static final int MAGIC = 0x53415601;

    static void send(Path directory, DataOutputStream out) throws IOException {
        new com.openggf.game.save.SaveManager(directory).flushPendingWrites();
        byte[] bytes = snapshot(directory);
        out.writeByte(SessionWire.SAVED);
        SessionWire.writeSave(out, bytes);
        out.flush();
    }

    static void restore(Path directory, byte[] snapshot) throws IOException {
        if (snapshot.length == 0) return;
        SessionWire.bounded(snapshot.length, 1, SessionWire.MAX_SAVE);
        var in = new DataInputStream(new ByteArrayInputStream(snapshot));
        SessionWire.expect(in.readInt(), MAGIC);
        for (int i = 0; ; i++) {
            int length = SessionWire.bounded(in.readInt(), 0, 512);
            if (length == 0) break;
            SessionWire.bounded(i, 0, MAX_FILES - 1);
            byte[] name = new byte[length];
            in.readFully(name);
            String relative = new String(name, StandardCharsets.US_ASCII);
            validate(relative);
            Path target = directory.resolve(relative);
            Files.createDirectories(target.getParent());
            byte[] content = new byte[SessionWire.bounded(in.readInt(), 0, in.available())];
            in.readFully(content);
            Files.write(target, content, StandardOpenOption.CREATE_NEW);
        }
        SessionWire.expect(in.available(), 0);
    }

    static byte[] snapshot(Path directory) throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) return new byte[0];
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid save root");
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        int files = 0;
        try (var tree = Files.walk(directory, MAX_COMPONENTS + 1)) {
            var entries = tree.iterator();
            while (entries.hasNext()) {
                Path path = entries.next();
                if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) continue;
                String relative = directory.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/");
                if (relative.startsWith("image-cache/")) continue;
                validate(relative);
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || ++files > MAX_FILES) {
                    throw new IOException("Invalid save entry");
                }
                out.writeInt(relative.length());
                out.write(relative.getBytes(StandardCharsets.US_ASCII));
                int limit = SessionWire.MAX_SAVE - bytes.size() - 8;
                if (limit < 0) throw new IOException("Save too large");
                try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    byte[] data = input.readNBytes(limit + 1);
                    out.writeInt(SessionWire.bounded(data.length, 0, limit));
                    out.write(data);
                }
            }
        }
        out.writeInt(0);
        return bytes.toByteArray();
    }

    private static void validate(String relative) throws IOException {
        String[] parts = relative.split("/", -1);
        SessionWire.bounded(parts.length, 1, MAX_COMPONENTS);
        SessionWire.bounded(relative.length(), 1, 512);
        for (String part : parts) {
            if (!part.matches("[a-zA-Z0-9_.-]{1,128}") || part.endsWith(".")
                    || part.matches("(?i)(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9])([.].*)?")) {
                throw new IOException("Invalid save name");
            }
        }
    }
}
