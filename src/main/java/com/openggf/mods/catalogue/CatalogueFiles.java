package com.openggf.mods.catalogue;

import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.mods.marketplace.ModShelf.Failure;
import com.openggf.mods.marketplace.ModShelf.ShelfException;
import com.openggf.mods.marketplace.ModShelf.Transfer;
import com.openggf.platform.HexBytes;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Shared bounds for the static publisher, browser cache and package staging area. */
public final class CatalogueFiles {
    private CatalogueFiles() { }

    /** Tells an unchanged file from a replaced or edited one, without reading it. */
    record Stamp(long size, FileTime modified, Object key) {
        static Stamp of(Path file) throws IOException {
            var info = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return new Stamp(info.isRegularFile() ? info.size() : -1, info.lastModifiedTime(), info.fileKey());
        }
    }

    static void requireSafePath(Path path) throws IOException {
        for (Path part = path; part != null; part = part.getParent()) {
            if (Files.isSymbolicLink(part)) throw new IOException("Symlink in catalogue storage");
        }
    }

    static void directory(Path path) throws IOException {
        requireSafePath(path);
        Files.createDirectories(path);
        requireSafePath(path);
    }

    static void atomicWrite(Path file, byte[] bytes) throws IOException {
        try (var staged = stage(file, bytes)) {
            staged.publish();
        }
    }

    static Staged stage(Path file, byte[] bytes) throws IOException {
        requireSafePath(file);
        Path pending = Files.createTempFile(file.getParent(), ".pending-", ".tmp");
        try {
            Files.write(pending, bytes, LinkOption.NOFOLLOW_LINKS);
            return new Staged(file, pending);
        } catch (IOException | SecurityException failure) {
            Files.deleteIfExists(pending);
            throw failure;
        }
    }

    record Staged(Path file, Path pending) implements AutoCloseable {
        void publish() throws IOException {
            requireSafePath(file);
            Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }

        @Override public void close() {
            tidy(pending);
        }
    }

    /** Removes a working file. A leftover one is no reason to call what was already installed a failure. */
    static void tidy(Path pending) {
        try {
            Files.deleteIfExists(pending);
        } catch (IOException | SecurityException failure) {
            Logger.getLogger(CatalogueFiles.class.getName()).log(Level.WARNING, "Cannot remove a temporary file", failure);
        }
    }

    public static byte[] read(Path path, int limit) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected regular file " + path.getFileName());
        try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Oversized " + path.getFileName());
            return bytes;
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public static String sha256(byte[] bytes) {
        return HexBytes.format(digest().digest(bytes));
    }

    /** Never interpret an archive until its exact signed length and digest have matched. */
    public static void copyPackage(InputStream input, OutputStream output, ModCatalogue.Release release) throws IOException {
        copyPackage(input, output, release, new Transfer());
    }

    static void copyPackage(InputStream input, OutputStream output, ModCatalogue.Release release, Transfer transfer)
            throws IOException {
        var digest = digest();
        long remaining = release.size();
        byte[] buffer = new byte[32 * 1024];
        for (int n; (n = input.read(buffer, 0, (int) Math.min(buffer.length, remaining + 1))) != -1; ) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException("Cancelled");
            remaining -= n;
            if (remaining < 0)
                throw new ShelfException(Failure.BAD_DOWNLOAD, "Package grew during copy " + release.id());
            transfer.advance(release.size() - remaining, release.size());
            digest.update(buffer, 0, n);
            output.write(buffer, 0, n);
        }
        if (remaining != 0 || !HexBytes.format(digest.digest()).equals(release.sha256()))
            throw new ShelfException(Failure.BAD_DOWNLOAD, "Package digest mismatch for " + release.id());
    }

    public static PixelImage image(byte[] png, Screenshot expected) throws IOException {
        if (png.length != expected.size() || !sha256(png).equals(expected.sha256()))
            throw new IOException("Screenshot digest mismatch");
        var info = PngCodec.info(png);
        if (info.width() != expected.width() || info.height() != expected.height())
            throw new IOException("Screenshot dimensions differ from the signed listing");
        return PngCodec.decode(png);
    }
}
