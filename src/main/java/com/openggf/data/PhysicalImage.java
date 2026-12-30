package com.openggf.data;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntFunction;

/**
 * One user-supplied ROM file as the catalogue sees it: path, size and the
 * header titles at {@code 0} and at the lock-on slot {@code 0x200000}.
 *
 * <p>Probing reads only the header fields. Readers and their window
 * fingerprints are memoised on demand. Breaking a tie checks the file
 * bodies but only caches a reader for the winner. A discarded lock-on
 * keeps a whole-file fingerprint in case another game needs its bytes.
 */
public final class PhysicalImage {

    /** Offset of the second cartridge header in a lock-on dump. */
    public static final int LOCK_ON_HEADER_OFFSET = 0x200000;

    private final Path path;
    private final long size;
    private final RomHeaderName headerAt0;
    private final RomHeaderName headerAtLockOn;
    private final Object lock = new Object();
    private RomByteReader reader;
    private RomFingerprint checkedLockOn;
    private final Map<Long, RomFingerprint> fingerprints = new HashMap<>();

    private PhysicalImage(Path path, long size, RomHeaderName headerAt0, RomHeaderName headerAtLockOn,
            RomByteReader preloaded) {
        this.path = Objects.requireNonNull(path, "path");
        this.size = size;
        this.headerAt0 = Objects.requireNonNull(headerAt0, "headerAt0");
        this.headerAtLockOn = Objects.requireNonNull(headerAtLockOn, "headerAtLockOn");
        this.reader = preloaded;
    }

    /** Probes a file on disk, reading only its size and header titles. */
    public static PhysicalImage probe(Path path) throws IOException {
        Path normalized = path.toAbsolutePath().normalize();
        try (FileChannel channel = FileChannel.open(normalized, StandardOpenOption.READ)) {
            long size = channel.size();
            return new PhysicalImage(normalized, size,
                    headerAt(channel, size, 0),
                    headerAt(channel, size, LOCK_ON_HEADER_OFFSET),
                    null);
        }
    }

    /**
     * Describes an in-memory image, for classifier tests and callers that
     * already hold the bytes. {@code label} stands in for the path.
     */
    public static PhysicalImage ofBytes(Path label, byte[] data) {
        RomByteReader reader = RomByteReader.fromBytes(data);
        IntFunction<String> title = offset -> new String(reader.slice(offset, RomHeaderName.NAME_LENGTH));
        return new PhysicalImage(label, data.length,
                headerAt(data.length, 0, title),
                headerAt(data.length, LOCK_ON_HEADER_OFFSET, title),
                reader);
    }

    public Path path() {
        return path;
    }

    public long size() {
        return size;
    }

    public RomHeaderName headerAt0() {
        return headerAt0;
    }

    public RomHeaderName headerAtLockOn() {
        return headerAtLockOn;
    }

    /** Loads (once) and returns the whole image as a reader. */
    public RomByteReader reader() throws IOException {
        synchronized (lock) {
            if (reader == null) {
                reader = RomByteReader.fromBytes(readInto(null));
            }
            return reader;
        }
    }

    /** Read exactly the probed layout, including on a retry after a failed tie check. */
    private byte[] readInto(byte[] buffer) throws IOException {
        if (size > Integer.MAX_VALUE) {
            throw new IOException("ROM image too large to buffer: " + path);
        }
        try (FileChannel file = FileChannel.open(path, StandardOpenOption.READ)) {
            // Check before allocating, then guard against changes during the read.
            if (file.size() == size) {
                int length = (int) size;
                if (buffer == null || buffer.length < length) {
                    buffer = new byte[length];
                }
                var in = Channels.newInputStream(file);
                if (in.readNBytes(buffer, 0, length) == length && in.read() == -1) {
                    checkContents(buffer, length);
                    return buffer;
                }
            }
        }
        throw new IOException("ROM image size changed since probing: " + path);
    }

    private void checkContents(byte[] bytes, int length) throws IOException {
        if (checkedLockOn != null) {
            if (!checkedLockOn.equals(RomFingerprint.of(bytes, 0, length))) {
                throw new IOException("ROM image changed since the tie check: " + path);
            }
            return;
        }
        // The reusable buffer can extend past the end of this image.
        IntFunction<String> title = offset -> new String(bytes, offset, RomHeaderName.NAME_LENGTH);
        if (headerAt(length, 0, title) != headerAt0
                || headerAt(length, LOCK_ON_HEADER_OFFSET, title) != headerAtLockOn) {
            throw new IOException("ROM image headers changed since probing: " + path);
        }
    }

    private RomFingerprint tieFingerprint(byte[] bytes, int offset, int length) {
        // The window being verified can omit the half another game needs. On subsequent
        // reads checkContents has already compared the entire file with this fingerprint.
        if (headerAtLockOn != RomHeaderName.UNKNOWN) {
            if (checkedLockOn == null) {
                checkedLockOn = RomFingerprint.of(bytes, 0, (int) size);
            }
            if (length == size) {
                return checkedLockOn;
            }
        }
        return RomFingerprint.of(bytes, offset, length);
    }

    /** Fingerprint of the whole image, computed once on first use. */
    public RomFingerprint fingerprint() throws IOException {
        return fingerprint(0, (int) size);
    }

    /** Fingerprint of a window of the image, computed once on first use. */
    public RomFingerprint fingerprint(int offset, int length) throws IOException {
        long key = windowKey(offset, length);
        synchronized (lock) {
            RomFingerprint cached = fingerprints.get(key);
            if (cached == null) {
                byte[] bytes = reader().slice(offset, length);
                cached = RomFingerprint.of(bytes);
                fingerprints.put(key, cached);
            }
            return cached;
        }
    }

    private static long windowKey(int offset, int length) {
        return ((long) offset << 32) | (length & 0xFFFFFFFFL);
    }

    /**
     * One catalogue tie. Reuse a buffer for the file bodies, keeping an
     * immutable copy of the first in case directory order wins. Publish
     * only the winner, from the very bytes that were hashed.
     */
    static final class TieBreaker {
        private byte[] buffer;
        private Snapshot fallback;

        boolean verify(PhysicalImage image, RomIdentity rom, int offset, int length, boolean first) throws IOException {
            synchronized (image.lock) {
                if (image.reader != null) {
                    return RomIdentityTable.verify(rom, image.fingerprint(offset, length)).isPresent();
                }
                buffer = image.readInto(buffer);
                RomFingerprint fingerprint = image.tieFingerprint(buffer, offset, length);
                boolean verified = RomIdentityTable.verify(rom, fingerprint).isPresent();
                if (first || verified) {
                    var snapshot = new Snapshot(image, RomByteReader.fromBytes(buffer, 0, (int) image.size),
                            windowKey(offset, length), fingerprint);
                    if (verified) {
                        snapshot.retain();
                    } else {
                        fallback = snapshot;
                    }
                }
                return verified;
            }
        }

        void retainFallback() {
            if (fallback != null) {
                fallback.retain();
            }
        }

        private record Snapshot(PhysicalImage image, RomByteReader reader, long key, RomFingerprint fingerprint) {
            void retain() {
                synchronized (image.lock) {
                    // A caller may have opened the fallback while we checked the other files.
                    if (image.reader == null) {
                        image.reader = reader;
                        image.fingerprints.put(key, fingerprint);
                    }
                }
            }
        }
    }

    /** A cache key that changes when the file is replaced on disk. */
    public String changeToken() {
        try {
            return path + ":" + size + ":" + Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return path + ":" + size;
        }
    }

    @Override
    public String toString() {
        return path.getFileName() + " (" + size + " bytes, header " + headerAt0
                + (headerAtLockOn != RomHeaderName.UNKNOWN ? ", lock-on " + headerAtLockOn : "") + ")";
    }

    private static RomHeaderName headerAt(FileChannel channel, long size, long base) throws IOException {
        long end = base + RomHeaderName.INTERNATIONAL_NAME_OFFSET + RomHeaderName.NAME_LENGTH;
        if (end > size) {
            return RomHeaderName.UNKNOWN;
        }
        return RomHeaderName.of(
                readString(channel, base + RomHeaderName.DOMESTIC_NAME_OFFSET),
                readString(channel, base + RomHeaderName.INTERNATIONAL_NAME_OFFSET));
    }

    private static RomHeaderName headerAt(int size, int base, IntFunction<String> title) {
        long end = (long) base + RomHeaderName.INTERNATIONAL_NAME_OFFSET + RomHeaderName.NAME_LENGTH;
        if (end > size) {
            return RomHeaderName.UNKNOWN;
        }
        return RomHeaderName.of(title.apply(base + RomHeaderName.DOMESTIC_NAME_OFFSET),
                title.apply(base + RomHeaderName.INTERNATIONAL_NAME_OFFSET));
    }

    private static String readString(FileChannel channel, long offset) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(RomHeaderName.NAME_LENGTH);
        long position = offset;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, position);
            if (read < 0) {
                break;
            }
            position += read;
        }
        return new String(buffer.array(), 0, buffer.position());
    }
}
