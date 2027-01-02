package com.openggf.data;

import com.openggf.game.ModApi;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Represents a ROM for reading (and, for file-backed tools, writing).
 * Implements AutoCloseable for proper resource management.
 *
 * <p>A ROM is backed either by a file opened with {@link #open(String)} or by
 * an in-memory {@link RomByteReader} view supplied through
 * {@link #fromReader(RomByteReader, String)}. The engine's ROM catalogue hands
 * out the second kind: a logical ROM extracted from a lock-on dump, or a
 * composite assembled from two user-supplied images, has no file of its own.
 * In-memory ROMs are read-only and expose no {@link FileChannel}; gameplay
 * code reads through {@link #readBytes(long, int)}, {@link RomByteReader} or
 * {@link RomChannel}, never through the channel.
 */
@ModApi
public class Rom implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(Rom.class.getName());

    private FileChannel fileChannel;
    private final static int CHECKSUM_OFFSET = 0x018E;
    private final static int CHECKSUM_BUFFER_SIZE = 0x8000; // 32kB
    private final static int ROM_HEADER_OFFSET = 0x100;
    private final static int ROM_LENGTH_OFFSET = 0x01A4;
    private final static int DOMESTIC_NAME_LEN = 48;
    private final static int DOMESTIC_NAME_OFFSET = ROM_HEADER_OFFSET + 32;
    private final static int INTERNATIONAL_NAME_LEN = 48;
    private final static int INTERNATIONAL_NAME_OFFSET = DOMESTIC_NAME_OFFSET + DOMESTIC_NAME_LEN;

    // Pre-allocated buffers for small reads (avoid per-call allocations)
    private final ByteBuffer buffer1 = ByteBuffer.allocate(1);
    private final ByteBuffer buffer2 = ByteBuffer.allocate(2);
    private final ByteBuffer buffer4 = ByteBuffer.allocate(4);

    // Cached file size for bounds checking (set on open)
    private long fileSize = -1;

    // Immutable ROM assets are shared by all decoders for this open ROM.
    // Keep ownership here rather than in a static cache so closing/replacing
    // a ROM releases the cache and cannot mix assets from different games.
    private RomByteReader byteReader;

    // Independent handles can share a source. Two separately opened hosts remain distinct
    // even if their readers, file paths and descriptions happen to be identical.
    private volatile Object sourceIdentity;

    /** In-memory backing view; non-null only for reader-backed ROMs. */
    private RomByteReader memoryView;
    private boolean memoryOpen;
    private String description = "";

    public Rom() {
        this.sourceIdentity = new Object();
    }

    private Rom(RomByteReader view, String description, Object sourceIdentity) {
        this.sourceIdentity = sourceIdentity;
        this.memoryView = view;
        this.byteReader = view;
        this.memoryOpen = true;
        this.fileSize = view.size();
        this.description = description;
    }

    /**
     * Wraps an in-memory ROM view. The result reports {@link #isOpen()} until
     * {@link #close()}, serves every read from the view, rejects writes, and
     * returns {@code null} from {@link #getFileChannel()}.
     *
     * @param view        bytes of the logical ROM, address 0 at the view's start
     * @param description human-readable origin used in log messages
     */
    public static Rom fromReader(RomByteReader view, String description) {
        return new Rom(Objects.requireNonNull(view, "view"),
                Objects.requireNonNull(description, "description"), new Object());
    }

    final synchronized Rom borrow() throws IOException {
        if (!isOpen()) return new Rom();
        return new Rom(byteReader(), describe(), sourceIdentity);
    }

    final boolean sharesSource(Rom other) {
        return sourceIdentity == other.sourceIdentity;
    }

    /** True when this ROM serves bytes from memory rather than a file channel. */
    public boolean isInMemory() {
        return memoryView != null;
    }

    /** Human-readable origin of the bytes: the file path, or the catalogue description. */
    public String describe() {
        return description;
    }

    @com.openggf.game.EngineOnly
    public synchronized boolean open(String spath) {
        if (memoryView != null) {
            throw new IllegalStateException("An in-memory ROM cannot open a file");
        }
        byteReader = null;
        try {
            Path path = Path.of(spath);
            path = com.openggf.platform.PlatformRuntime.storage().userPath(path);
            LOGGER.fine(path.toString());
            // Open read-only. macOS restricts write access to quarantined files
            // when launched from Finder. Write methods exist for ROM tools but
            // are not used during normal engine operation.
            fileChannel = FileChannel.open(path, StandardOpenOption.READ);
            fileSize = fileChannel.size();
            sourceIdentity = new Object();
            description = path.toString();
            return true;
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to open ROM: " + spath, e);
            return false;
        }
    }

    /**
     * Closes the ROM file channel and releases resources.
     *
     * <p>Not {@code @EngineOnly}: mods own the {@link #fromReader} views they create and
     * close them with try-with-resources.
     */
    @Override
    public synchronized void close() {
        byteReader = null;
        memoryOpen = false;
        if (fileChannel != null) {
            try {
                fileChannel.close();
                LOGGER.fine("ROM file channel closed");
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Error closing ROM file channel", e);
            }
            fileChannel = null;
        }
    }

    /**
     * Checks if the ROM is currently open.
     */
    public boolean isOpen() {
        if (memoryView != null) {
            return memoryOpen;
        }
        return fileChannel != null && fileChannel.isOpen();
    }

    synchronized RomByteReader byteReader() throws IOException {
        if (!isOpen()) {
            throw new IOException("Cannot buffer a closed ROM");
        }
        if (byteReader == null) {
            byteReader = new RomByteReader(readAllBytes());
        }
        return byteReader;
    }

    /**
     * Returns the underlying file channel, or {@code null} for an in-memory
     * ROM. Engine code must not read through the channel: its position is
     * shared mutable state and catalogue-served ROMs have no channel at all.
     * Use {@link #readBytes(long, int)}, {@link RomByteReader#fromRom(Rom)} or
     * {@link RomChannel#at(Rom, long)} instead.
     */
    @com.openggf.game.EngineOnly
    public FileChannel getFileChannel() {
        return fileChannel;
    }

    private synchronized FileChannel requireFileChannel() throws IOException {
        if (fileChannel == null) {
            throw new IOException("Cannot read a closed ROM");
        }
        return fileChannel;
    }

    public long getSize() throws IOException {
        if (memoryView != null) {
            return memoryView.size();
        }
        return fileSize >= 0 ? fileSize : requireFileChannel().size();
    }

    /**
     * Read the whole ROM into memory.
     */
    public byte[] readAllBytes() throws IOException {
        if (memoryView != null) {
            requireMemoryOpen();
            return memoryView.slice(0, memoryView.size());
        }
        FileChannel channel = requireFileChannel();
        int size = checkedFileLength();
        ByteBuffer buffer = ByteBuffer.allocate(size);
        readFully(channel, buffer, 0, size);
        return buffer.array();
    }

    /** Like readAllBytes, pin the current file contents even if a reader snapshot exists. */
    void updateDigest(MessageDigest digest) throws IOException {
        if (memoryView != null) {
            requireMemoryOpen();
            RomFingerprint.update(memoryView, digest, null);
            return;
        }
        FileChannel channel = requireFileChannel();
        int size = checkedFileLength();
        ByteBuffer block = ByteBuffer.allocate(Math.min(CHECKSUM_BUFFER_SIZE, size));
        for (int offset = 0; offset < size;) {
            int count = Math.min(block.capacity(), size - offset);
            block.clear().limit(count);
            readFully(channel, block, offset, size);
            digest.update(block.array(), 0, count);
            offset += count;
        }
    }

    private int checkedFileLength() throws IOException {
        long size = getSize();
        if (size > Integer.MAX_VALUE) {
            throw new IOException("ROM too large to buffer in memory: " + size + " bytes");
        }
        return (int) size;
    }

    private static void readFully(FileChannel channel, ByteBuffer buffer, int offset, int size) throws IOException {
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, offset);
            if (read < 0) {
                throw new IOException("Unable to read entire ROM (read " + offset + " of " + size + " bytes)");
            }
            offset += read;
        }
    }

    public int readAddrRange() throws IOException {
        return read32BitAddr(ROM_LENGTH_OFFSET);
    }

    @com.openggf.game.EngineOnly
    public void writeSize(int size) throws IOException {
        write32BitAddr(size, ROM_LENGTH_OFFSET);
        fileChannel.force(true); // Ensure the changes are written to the file
    }

    /**
     * Sums the ROM the way the Mega Drive header checksum is defined.
     *
     * <p>Positional reads, for the same reason as {@link #readString}: this
     * walks the whole file, and a concurrent reader moving the shared channel
     * position would make it skip or repeat a block.
     */
    public int calculateChecksum() throws IOException {
        if (memoryView != null) {
            requireMemoryOpen();
            int count = 0;
            int size = memoryView.size();
            for (int i = 512; i < size; i += 2) {
                int num = memoryView.readU8(i) << 8;
                if (i + 1 < size) {
                    num |= memoryView.readU8(i + 1);
                }
                count = (count + num) & 0xFFFF;
            }
            return count;
        }
        FileChannel channel = requireFileChannel();
        ByteBuffer buffer = ByteBuffer.allocate(CHECKSUM_BUFFER_SIZE);
        long position = 512; // Skip the first 512 bytes
        int count = 0;

        int read;
        while ((read = channel.read(buffer, position)) != -1) {
            position += read;
            buffer.flip();
            for (int i = 0; i < buffer.limit(); i += 2) {
                int num = Byte.toUnsignedInt(buffer.get(i)) << 8;
                if (i + 1 < buffer.limit()) {
                    num |= Byte.toUnsignedInt(buffer.get(i + 1));
                }
                count = (count + num) & 0xFFFF;
            }
            buffer.clear();
        }

        return count;
    }

    public int readChecksum() throws IOException {
        return read16BitAddr(CHECKSUM_OFFSET);
    }

    @com.openggf.game.EngineOnly
    public void writeChecksum(int checksum) throws IOException {
        write16BitAddr(checksum, CHECKSUM_OFFSET);
        fileChannel.force(true); // Ensure the changes are written to the file
    }

    public String readDomesticName() throws IOException {
        return readString(DOMESTIC_NAME_OFFSET, DOMESTIC_NAME_LEN);
    }

    public String readInternationalName() throws IOException {
        return readString(INTERNATIONAL_NAME_OFFSET, INTERNATIONAL_NAME_LEN);
    }

    public byte readByte(long offset) throws IOException {
        if (offset < 0 || offset >= fileSize) {
            throw new IOException("ROM read out of bounds: offset=" + offset + " size=" + fileSize);
        }
        if (memoryView != null) {
            requireMemoryOpen();
            return (byte) memoryView.readU8((int) offset);
        }
        synchronized (this) {
            if (byteReader != null) {
                // Every write clears the cached snapshot, so it holds the current file bytes.
                return (byte) byteReader.readU8((int) offset);
            }
            buffer1.clear();
            requireFileChannel().read(buffer1, offset);
            buffer1.flip();
            return buffer1.get();
        }
    }

    public byte[] readBytes(long offset, int count) throws IOException {
        if (offset < 0 || offset + count > fileSize) {
            throw new IOException("ROM read out of bounds: offset=0x" + Long.toHexString(offset) + " + " + count + " > size=" + fileSize);
        }
        if (memoryView != null) {
            requireMemoryOpen();
            return memoryView.slice((int) offset, count);
        }
        synchronized (this) {
            if (byteReader != null) {
                // Every write clears the cached snapshot, so it holds the current file bytes;
                // copying from it skips the channel read and its intermediate buffer.
                return byteReader.slice((int) offset, count);
            }
            ByteBuffer buffer = ByteBuffer.allocate(count);
            int bytesRead = requireFileChannel().read(buffer, offset);
            if (bytesRead < count) {
                throw new IOException("ROM short read at offset 0x" + Long.toHexString(offset) + ": expected " + count + " bytes, got " + bytesRead);
            }
            return Arrays.copyOf(buffer.array(), bytesRead);
        }
    }

    public int read16BitAddr(long offset) throws IOException {
        if (offset < 0 || offset + 2 > fileSize) {
            throw new IOException("ROM read out of bounds: offset=0x" + Long.toHexString(offset) + " + 2 > size=" + fileSize);
        }
        if (memoryView != null) {
            requireMemoryOpen();
            return memoryView.readU16BE((int) offset);
        }
        synchronized (this) {
            buffer2.clear();
            requireFileChannel().read(buffer2, offset);

            buffer2.flip();
            return (Byte.toUnsignedInt(buffer2.get()) << 8) | Byte.toUnsignedInt(buffer2.get());
        }
    }

    public int read32BitAddr(long offset) throws IOException {
        if (offset < 0 || offset + 4 > fileSize) {
            throw new IOException("ROM read out of bounds: offset=0x" + Long.toHexString(offset) + " + 4 > size=" + fileSize);
        }
        if (memoryView != null) {
            requireMemoryOpen();
            return memoryView.readU32BE((int) offset);
        }
        synchronized (this) {
            buffer4.clear();
            requireFileChannel().read(buffer4, offset);

            buffer4.flip();

            int result = (Byte.toUnsignedInt(buffer4.get()) << 24) |
                    (Byte.toUnsignedInt(buffer4.get()) << 16) |
                    (Byte.toUnsignedInt(buffer4.get()) << 8) |
                    Byte.toUnsignedInt(buffer4.get());

            return result;
        }
    }

    @com.openggf.game.EngineOnly
    public synchronized void write16BitAddr(int addr, long offset) throws IOException {
        requireWritable();
        byteReader = null;
        ByteBuffer buffer = ByteBuffer.allocate(2);
        buffer.put((byte) ((addr >> 8) & 0xFF));
        buffer.put((byte) (addr & 0xFF));
        buffer.flip();
        fileChannel.position(offset);
        fileChannel.write(buffer);
    }

    @com.openggf.game.EngineOnly
    public synchronized void write32BitAddr(int addr, long offset) throws IOException {
        requireWritable();
        byteReader = null;
        ByteBuffer buffer = ByteBuffer.allocate(4);
        buffer.put((byte) ((addr >> 24) & 0xFF));
        buffer.put((byte) ((addr >> 16) & 0xFF));
        buffer.put((byte) ((addr >> 8) & 0xFF));
        buffer.put((byte) (addr & 0xFF));
        buffer.flip();
        fileChannel.position(offset);
        fileChannel.write(buffer);
    }

    private void requireWritable() throws IOException {
        if (memoryView != null) {
            throw new IOException("In-memory ROM views are read-only: " + description);
        }
    }

    private void requireMemoryOpen() throws IOException {
        if (!memoryOpen) {
            throw new IOException("ROM is closed: " + description);
        }
    }

    /**
     * Reads a fixed-length header string.
     *
     * <p>Like the numeric reads, this uses positional reads so a concurrent
     * prepared level build cannot change which bytes this operation returns.
     */
    private String readString(long offset, int length) throws IOException {
        if (offset < 0 || offset + length > fileSize) {
            throw new IOException("ROM read out of bounds: offset=0x" + Long.toHexString(offset) + " + " + length + " > size=" + fileSize);
        }
        if (memoryView != null) {
            requireMemoryOpen();
            return new String(memoryView.slice((int) offset, length)).trim();
        }
        FileChannel channel = requireFileChannel();
        ByteBuffer buffer = ByteBuffer.allocate(length);
        long position = offset;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, position);
            if (read < 0) {
                break;
            }
            position += read;
        }
        return new String(buffer.array()).trim();
    }
}
