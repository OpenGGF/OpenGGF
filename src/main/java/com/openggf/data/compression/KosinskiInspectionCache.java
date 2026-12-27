package com.openggf.data.compression;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Memoises Kosinski archive inspections per ROM.
 *
 * <p>On a miss, walk the compressed commands in a view of the ROM and
 * count the output. Only the lengths and module count are cached. The S3K
 * queues still own the compressed bytes and prepare the actual output.
 *
 * <p>Thread-safe: a prepared level build may warm entries on its own thread
 * while the frame thread submits jobs.
 */
public final class KosinskiInspectionCache {
    /** Bounded read for moduled archives, matching the module queue's window. */
    private static final int MODULED_INSPECTION_LIMIT = 0x40000;
    private static final int FILE_READ_SIZE = 4096;

    private static final Map<Rom, Map<Long, KosinskiReader.StandardArchiveInfo>> STANDARD =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Rom, Map<Long, KosinskiReader.ModuledArchiveInfo>> MODULED =
            Collections.synchronizedMap(new WeakHashMap<>());

    private KosinskiInspectionCache() {
    }

    /**
     * A standard stream can run up to the end of the ROM. Its terminator
     * determines the exact compressed length.
     */
    public static KosinskiReader.StandardArchiveInfo inspectStandard(Rom rom, int source)
            throws IOException {
        Map<Long, KosinskiReader.StandardArchiveInfo> perRom =
                STANDARD.computeIfAbsent(rom, ignored -> new ConcurrentHashMap<>());
        KosinskiReader.StandardArchiveInfo cached = perRom.get((long) source);
        if (cached != null) {
            return cached;
        }
        long remaining = rom.getSize() - source;
        if (source < 0 || remaining < 2) {
            throw new IOException("Kosinski source is outside ROM: 0x"
                    + Integer.toHexString(source));
        }
        if (remaining > Integer.MAX_VALUE) {
            throw new IOException("Kosinski stream exceeds Java inspection limit");
        }
        int length = (int) remaining;
        var info = KosinskiReader.inspectStandard(length, window(rom, source, length));
        perRom.putIfAbsent((long) source, info);
        return info;
    }

    /**
     * Returns the Kosinski Moduled archive info at {@code source}, inspecting
     * the same bounded window the module queue always read on a miss.
     */
    public static KosinskiReader.ModuledArchiveInfo inspectModuled(Rom rom, int source)
            throws IOException {
        Map<Long, KosinskiReader.ModuledArchiveInfo> perRom =
                MODULED.computeIfAbsent(rom, ignored -> new ConcurrentHashMap<>());
        KosinskiReader.ModuledArchiveInfo cached = perRom.get((long) source);
        if (cached != null) {
            return cached;
        }
        long remaining = rom.getSize() - source;
        if (source < 0 || remaining < 2) {
            throw new IOException("KosM source is outside ROM: 0x"
                    + Integer.toHexString(source));
        }
        int length = (int) Math.min(remaining, MODULED_INSPECTION_LIMIT);
        var info = KosinskiReader.inspectModuled(length, window(rom, source, length));
        perRom.putIfAbsent((long) source, info);
        return info;
    }

    private static KosinskiReader.ReadByteFunction window(Rom rom, int source, int length)
            throws IOException {
        if (rom.isInMemory() && rom.isOpen()) {
            return RomByteReader.fromRom(rom).window(source, length)::readU8;
        }
        // For a newly opened file, requesting its shared reader would buffer
        // the entire ROM. Fetch small blocks as the parser advances and
        // let Rom.readBytes report unavailable or closed sources.
        return new KosinskiReader.ReadByteFunction() {
            private int start;
            private byte[] block;

            @Override
            public int read(int position) throws IOException {
                if (block == null || position < start || position - start >= block.length) {
                    int count = Math.min(FILE_READ_SIZE, length - position);
                    block = rom.readBytes((long) source + position, count);
                    start = position;
                }
                return block[position - start] & 0xFF;
            }
        };
    }

    /** Test seam: forgets every cached inspection. */
    public static void clear() {
        STANDARD.clear();
        MODULED.clear();
    }
}
