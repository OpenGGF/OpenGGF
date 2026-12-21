package com.openggf.isolation.catalog;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Atomic, symlink-hardened local cache storing the raw verified signed catalog envelope JSON.
 * Cached bytes are always re-verified (Ed25519 signature, expiry, watermark) before use.
 */
final class SignedCatalogCache {
    private static final String CACHE_DIR_NAME = "catalog-cache";
    private static final String ENVELOPE_FILE_NAME = "catalog-envelope.json";
    private static final int BUFFER_BYTES = 8192;

    private final Path storeRoot;
    private final Path cacheDir;
    private final Path cacheFile;

    SignedCatalogCache(Path storeRoot) {
        this.storeRoot = Objects.requireNonNull(storeRoot, "storeRoot").toAbsolutePath().normalize();
        this.cacheDir = this.storeRoot.resolve(CACHE_DIR_NAME);
        this.cacheFile = this.cacheDir.resolve(ENVELOPE_FILE_NAME);
    }

    Optional<byte[]> read(int maxBytes) throws IOException {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        if (Files.isSymbolicLink(storeRoot)) {
            throw new IOException("Isolated store root must not be a symbolic link");
        }
        if (Files.notExists(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (!Files.isDirectory(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Isolated store root is not a directory");
        }
        if (Files.isSymbolicLink(cacheDir)) {
            throw new IOException("Catalog cache directory must not be a symbolic link");
        }
        if (Files.notExists(cacheDir, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        if (!Files.isDirectory(cacheDir, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Catalog cache path is not a directory");
        }
        if (Files.isSymbolicLink(cacheFile)) {
            throw new IOException("Catalog cache file must not be a symbolic link");
        }
        if (Files.notExists(cacheFile, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        Path realRoot = storeRoot.toRealPath();
        Path realFile = cacheFile.toRealPath();
        if (!realFile.startsWith(realRoot)) {
            throw new IOException("Catalog cache file escapes isolated store root");
        }

        BasicFileAttributes before = Files.readAttributes(
                cacheFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!before.isRegularFile() || before.isSymbolicLink()) {
            throw new IOException("Catalog cache file is not a regular file");
        }
        if (before.size() == 0L || before.size() > maxBytes) {
            return Optional.empty();
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream((int) before.size());
        long total = 0L;
        try (FileChannel channel = FileChannel.open(cacheFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            ByteBuffer buffer = ByteBuffer.allocate(BUFFER_BYTES);
            while (channel.read(buffer) != -1) {
                buffer.flip();
                int len = buffer.remaining();
                total += len;
                if (total > maxBytes) {
                    throw new IOException("Catalog cache file exceeded byte limit during read");
                }
                out.write(buffer.array(), 0, len);
                buffer.clear();
            }
        }
        BasicFileAttributes after = Files.readAttributes(
                cacheFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!sameFileIdentity(before, after)) {
            throw new IOException("Catalog cache file changed identity during read");
        }
        return Optional.of(out.toByteArray());
    }

    void writeAtomically(byte[] envelopeBytes) throws IOException {
        Objects.requireNonNull(envelopeBytes, "envelopeBytes");
        if (envelopeBytes.length == 0) {
            throw new IOException("Refusing to cache empty catalog envelope");
        }
        Path parent = storeRoot.getParent();
        if (parent != null && Files.isSymbolicLink(parent)) {
            throw new IOException("Isolated store parent must not be a symbolic link");
        }
        if (Files.isSymbolicLink(storeRoot)) {
            throw new IOException("Isolated store root must not be a symbolic link");
        }
        if (Files.notExists(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(storeRoot);
        } else if (!Files.isDirectory(storeRoot, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Isolated store root is not a directory");
        }
        if (Files.isSymbolicLink(cacheDir)) {
            throw new IOException("Catalog cache directory must not be a symbolic link");
        }
        if (Files.notExists(cacheDir, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(cacheDir);
        } else if (!Files.isDirectory(cacheDir, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Catalog cache path is not a directory");
        }
        Path realRoot = storeRoot.toRealPath();
        if (!cacheDir.toRealPath().startsWith(realRoot)) {
            throw new IOException("Catalog cache directory escapes isolated store root");
        }
        if (Files.isSymbolicLink(cacheFile)) {
            throw new IOException("Catalog cache file must not be a symbolic link");
        }

        Path temp = cacheDir.resolve(".catalog-" + UUID.randomUUID() + ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(
                    temp,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buf = ByteBuffer.wrap(envelopeBytes);
                while (buf.hasRemaining()) {
                    channel.write(buf);
                }
                channel.force(true);
            }
            Files.move(temp, cacheFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static boolean sameFileIdentity(BasicFileAttributes before, BasicFileAttributes after) {
        if (before.fileKey() != null && after.fileKey() != null) {
            return before.fileKey().equals(after.fileKey());
        }
        return before.size() == after.size()
                && Objects.equals(before.creationTime(), after.creationTime())
                && Objects.equals(before.lastModifiedTime(), after.lastModifiedTime());
    }
}
