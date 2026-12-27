package com.openggf.tools;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.zip.*;

/** Private lab data only. Exact identity checked before inflating. Never pass this file to an exporter. */
final class LocalFile {
    static final int LIMIT = 1 << 20;
    private static byte[] digest(byte[] bytes) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(bytes);
    }
    static void publish(Path path, String id, byte[] data) throws Exception {
        if (data.length > LIMIT)
            throw new IOException("payload too large");
        var buffer = new ByteArrayOutputStream();
        try (var d = new DataOutputStream(buffer)) {
            d.writeInt(0x4f475301);
            d.writeUTF(id);
            d.writeInt(data.length);
            d.write(digest(data));
            try (var out = new DeflaterOutputStream(d)) {
                out.write(data);
            }
        }
        if (buffer.size() > LIMIT)
            throw new IOException("file too large");
        Path tmp = Files.createTempFile(path.getParent(), "pause-", ".tmp");
        try {
            Files.write(tmp, buffer.toByteArray());
            try (var ch = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ch.force(true);
            }
            read(tmp, id);
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
    static byte[] read(Path file, String id) throws Exception {
        try (var d = new DataInputStream(
                 new BufferedInputStream(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)))) {
            if (Files.size(file) > LIMIT || d.readInt() != 0x4f475301 || !id.equals(d.readUTF()))
                throw new IOException("incompatible local file");
            int n = d.readInt();
            if (n < 0 || n > LIMIT)
                throw new IOException("bad size");
            byte[] expected = new byte[32];
            d.readFully(expected);
            try (var z = new DataInputStream(new InflaterInputStream(d))) {
                byte[] result = new byte[n];
                z.readFully(result);
                if (z.read() != -1 || !MessageDigest.isEqual(expected, digest(result)))
                    throw new IOException("corrupt local file");
                return result;
            }
        }
    }
}
