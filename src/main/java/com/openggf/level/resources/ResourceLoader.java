package com.openggf.level.resources;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.KosinskiReader;
import com.openggf.data.compression.NemesisReader;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/**
 * Loads level resources from ROM with support for overlay composition.
 *
 * <p>Overlay loading works by:
 * <ol>
 *   <li>Pre-reading bounded mod assets and validating their source/output budgets</li>
 *   <li>Allocating a destination buffer, then decoding ROM sources sequentially</li>
 *   <li>Copying each result at its destOffset</li>
 *   <li>Operations are applied in order, so overlays overwrite base data</li>
 * </ol>
 *
 * <p>This class does NOT cache results. Callers should cache the returned
 * byte arrays if reuse is needed. This ensures that loading HTZ doesn't
 * accidentally mutate cached EHZ data.
 *
 * <p>Example:
 * <pre>{@code
 * ResourceLoader loader = new ResourceLoader(rom);
 *
 * // Load HTZ patterns with overlay
 * List<LoadOp> patternOps = htzPlan.getPatternOps();
 * byte[] patterns = loader.loadWithOverlays(patternOps, 0x10000);
 * }</pre>
 */
public class ResourceLoader {

    private static final Logger LOG = Logger.getLogger(ResourceLoader.class.getName());
    private static final boolean KOS_DEBUG_LOG = false;

    private final Rom rom;
    private final boolean strictModAssetsOnly;

    private int lastOpEndBytes;

    public ResourceLoader(Rom rom) {
        this.rom = rom;
        this.strictModAssetsOnly = false;
    }

    private ResourceLoader() {
        this.rom = null;
        this.strictModAssetsOnly = true;
    }

    /**
     * Creates a loader which accepts bounded mod assets only.
     *
     * <p>This is deliberately distinct from a nullable-ROM convention: any ROM
     * operation is rejected before a composed load reads its first asset.</p>
     */
    public static ResourceLoader forModAssetsOnly() {
        return new ResourceLoader();
    }

    /** Rejects unsupported sources without reading or allocating any resource data. */
    public void preflightSources(List<LoadOp> ops) throws IOException {
        if (ops == null) {
            throw new IllegalArgumentException("Load operations are required");
        }
        requireSupportedSources(ops);
    }

    /**
     * Destination offset one byte past the end of the <em>last</em> operation applied by the
     * most recent {@link #loadWithOverlays} call.
     *
     * <p>This is the composing decompressor's final write pointer, as distinct from the
     * composed buffer's total extent returned by {@code loadWithOverlays}: an overlay that
     * lands inside a larger base leaves the write pointer short of the buffer end. Callers
     * that need to reproduce a ROM routine which reads that pointer back (for example
     * Sonic 2's LoadZoneTiles, {@code move.w a1,d3} after its last {@code bsr.w KosDec} --
     * docs/s2disasm/s2.asm:6483-6494) must use this, not the buffer length.
     */
    public int lastOpEndBytes() {
        return lastOpEndBytes;
    }

    /**
     * Loads and composes data from multiple LoadOps into a single buffer.
     *
     * <p>The final buffer size is the maximum of all operations (base + overlays),
     * ensuring all data is included. For proper alignment (e.g., for 128-byte blocks),
     * callers should either use aligned base data or handle alignment themselves.
     *
     * @param ops            List of load operations to apply in order.
     *                       The first op should be the base (destOffset=0).
     * @param initialBufferSize Initial buffer size hint.
     * @return The composed byte array with all operations applied
     * @throws IOException if decompression or source reading fails
     */
    public byte[] loadWithOverlays(List<LoadOp> ops, int initialBufferSize) throws IOException {
        return loadWithRetainedBytes(ops, initialBufferSize, new byte[0]);
    }

    /** Internal resource handoff: prior physical bytes survive only unwritten spans. */
    public byte[] loadWithRetainedBytes(List<LoadOp> ops, int initialBufferSize,
                                       byte[] retained) throws IOException {
        java.util.Objects.requireNonNull(retained, "retained");
        if (ops == null || ops.isEmpty()) {
            throw new IllegalArgumentException("At least one LoadOp is required");
        }
        requireSupportedSources(ops);

        long outputCap = modOutputCap(ops);
        byte[][] cachedModData = null;
        if (outputCap != Long.MAX_VALUE) {
            if (initialBufferSize < 0) {
                throw new IllegalArgumentException("Initial buffer size must not be negative");
            }
            if (initialBufferSize > outputCap) {
                throw new IllegalArgumentException(
                        "Initial buffer size exceeds mod composed-output limit " + outputCap);
            }
            cachedModData = readModAssets(ops);
            preflightKnownModExtents(ops, cachedModData, outputCap);
        }

        if (initialBufferSize < 0) {
            throw new NegativeArraySizeException("Initial buffer size: " + initialBufferSize);
        }
        if (retained.length > outputCap) {
            throw new IOException("Retained resource bytes exceed source output limit");
        }
        byte[] buffer = Arrays.copyOf(retained, Math.max(initialBufferSize, retained.length));
        int usedLength = 0;
        lastOpEndBytes = 0;

        for (int i = 0; i < ops.size(); i++) {
            LoadOp op = ops.get(i);
            byte[] decompressed = cachedModData != null && cachedModData[i] != null
                    ? cachedModData[i]
                    : decompress(op);
            int destOffset = op.appendsToPrevious() ? usedLength : op.destOffsetBytes();
            int requiredSize = checkedComposedSize(destOffset, decompressed.length, outputCap);

            // Expand buffer if needed to accommodate this operation
            if (requiredSize > buffer.length) {
                buffer = Arrays.copyOf(buffer, requiredSize);
            }

            // Copy decompressed data into buffer at destOffset
            System.arraycopy(decompressed, 0, buffer, destOffset, decompressed.length);

            // Track the maximum extent of data
            usedLength = Math.max(usedLength, requiredSize);
            // ...and, separately, where this decode's write pointer stopped.
            lastOpEndBytes = requiredSize;

            if (op.appendsToPrevious()) {
                LOG.fine(String.format("Applied append: %s -> offset 0x%04X (%d bytes)",
                        describeSource(op), destOffset, decompressed.length));
            } else if (op.destOffsetBytes() > 0) {
                LOG.fine(String.format("Applied overlay: %s -> offset 0x%04X (%d bytes)",
                        describeSource(op), op.destOffsetBytes(), decompressed.length));
            } else {
                LOG.fine(String.format("Loaded base: %s (%d bytes)",
                        describeSource(op), decompressed.length));
            }
        }

        // Trim buffer to actual used size
        int resultLength = Math.max(usedLength, retained.length);
        if (resultLength < buffer.length) {
            buffer = Arrays.copyOf(buffer, resultLength);
        }

        return buffer;
    }

    /**
     * Loads and composes data from multiple LoadOps, with alignment enforcement.
     *
     * <p>Similar to {@link #loadWithOverlays(List, int)}, but the final buffer size
     * is rounded UP to the nearest multiple of the specified alignment.
     *
     * @param ops            List of load operations to apply in order.
     * @param initialBufferSize Initial buffer size hint.
     * @param alignment      Required alignment in bytes (e.g., 128 for blocks).
     * @return The composed byte array, sized to a multiple of alignment
     * @throws IOException if decompression or ROM reading fails
     */
    public byte[] loadWithOverlaysAligned(List<LoadOp> ops, int initialBufferSize, int alignment) throws IOException {
        byte[] buffer = loadWithOverlays(ops, initialBufferSize);

        // Round up to alignment boundary
        int remainder = buffer.length % alignment;
        if (remainder != 0) {
            int alignedSize = checkedComposedSize(
                    buffer.length, alignment - remainder, modOutputCap(ops));
            buffer = Arrays.copyOf(buffer, alignedSize);
        }

        return buffer;
    }

    /**
     * Loads a single LoadOp without overlay composition.
     * Equivalent to loadWithOverlays with a single-element list.
     */
    public byte[] loadSingle(LoadOp op) throws IOException {
        return decompress(op);
    }

    /** Loads a typed mod asset with a tighter, caller-specific byte budget. */
    public byte[] loadSingle(LoadOp op, int maxBytes) throws IOException {
        if (!(op.source() instanceof LoadSource.ModAsset asset))
            throw new IllegalArgumentException("A bounded load requires a mod asset");
        return asset.root().readBounded(asset.entryPath(), Math.min(maxBytes, asset.root().limits().maxAssetBytes()));
    }

    /**
     * Reads an operation from its source, decompressing ROM data when required.
     */
    private byte[] decompress(LoadOp op) throws IOException {
        if (op.source() instanceof LoadSource.ModAsset asset) {
            return asset.root().readBounded(
                    asset.entryPath(), asset.root().limits().maxAssetBytes());
        }

        requireRomAvailable();

        int romAddr = op.romAddr();
        return switch (op.compressionType()) {
            case KOSINSKI -> decompressKosinski(romAddr);
            case KOSINSKI_MODULED -> decompressKosinskiModuled(romAddr);
            case NEMESIS -> decompressNemesis(romAddr);
            case UNCOMPRESSED -> throw new UnsupportedOperationException(
                    "Uncompressed loading requires a size parameter. Use loadUncompressed() instead.");
        };
    }

    private static String describeSource(LoadOp op) {
        if (op.source() instanceof LoadSource.RomAddress source) {
            return String.format("ROM 0x%06X", source.addr());
        }
        LoadSource.ModAsset asset = (LoadSource.ModAsset) op.source();
        return asset.root().describe() + "!" + asset.entryPath();
    }

    private static long modOutputCap(List<LoadOp> ops) {
        long cap = Long.MAX_VALUE;
        for (LoadOp op : ops) {
            if (op.source() instanceof LoadSource.ModAsset asset) {
                cap = Math.min(cap, asset.root().limits().maxModValidationBytes());
            }
        }
        return cap;
    }

    private static byte[][] readModAssets(List<LoadOp> ops) throws IOException {
        byte[][] data = new byte[ops.size()][];
        for (int i = 0; i < ops.size(); i++) {
            if (ops.get(i).source() instanceof LoadSource.ModAsset asset) {
                data[i] = asset.root().readBounded(
                        asset.entryPath(), asset.root().limits().maxAssetBytes());
            }
        }
        return data;
    }

    private static void preflightKnownModExtents(
            List<LoadOp> ops, byte[][] cachedModData, long outputCap) throws IOException {
        int knownUsedLength = 0;
        boolean extentKnown = true;
        for (int i = 0; i < ops.size(); i++) {
            byte[] data = cachedModData[i];
            if (data == null) {
                extentKnown = false;
                continue;
            }
            LoadOp op = ops.get(i);
            if (op.appendsToPrevious() && !extentKnown) {
                continue;
            }
            int destOffset = op.appendsToPrevious() ? knownUsedLength : op.destOffsetBytes();
            int requiredSize = checkedComposedSize(destOffset, data.length, outputCap);
            if (extentKnown) {
                knownUsedLength = Math.max(knownUsedLength, requiredSize);
            }
        }
    }

    private static int checkedComposedSize(int destOffset, int dataLength, long outputCap)
            throws IOException {
        long requiredSize = (long) destOffset + dataLength;
        if (requiredSize > Integer.MAX_VALUE) {
            throw new IOException("Composed resource size exceeds Java array limit: " + requiredSize);
        }
        if (requiredSize > outputCap) {
            throw new IOException("Composed resource size " + requiredSize
                    + " exceeds mod output limit " + outputCap);
        }
        return (int) requiredSize;
    }

    /**
     * Decompresses Kosinski-compressed data from the specified ROM address.
     */
    private byte[] decompressKosinski(int romAddr) throws IOException {
        try (var channel = RomChannel.at(rom, romAddr)) {
            return KosinskiReader.decompress(channel, KOS_DEBUG_LOG);
        }
    }

    /**
     * Decompresses Kosinski Moduled data from the specified ROM address.
     * KosM data has a 2-byte BE header giving the total uncompressed size,
     * followed by standard Kosinski modules at 16-byte aligned boundaries.
     */
    private byte[] decompressKosinskiModuled(int romAddr) throws IOException {
        // Each module reads only its own bytes from the ROM, so no window of the ROM
        // is copied first (archives near the ROM end, e.g. the Gumball bonus stage
        // art at 0x3FEE2E in a 4MB ROM, need no special cap either).
        return KosinskiReader.decompressModuled(RomByteReader.fromRom(rom), romAddr);
    }

    /**
     * Decompresses Nemesis-compressed data from the specified ROM address.
     */
    private byte[] decompressNemesis(int romAddr) throws IOException {
        try (var channel = RomChannel.at(rom, romAddr)) {
            return NemesisReader.decompress(channel);
        }
    }

    /**
     * Loads uncompressed data from ROM.
     *
     * @param romAddr ROM address to read from
     * @param size    Number of bytes to read
     * @return The raw bytes from ROM
     * @throws IOException if reading fails
     */
    public byte[] loadUncompressed(int romAddr, int size) throws IOException {
        requireRomAvailable();
        return rom.readBytes(romAddr, size);
    }

    private void requireSupportedSources(List<LoadOp> ops) throws IOException {
        if (!strictModAssetsOnly) {
            return;
        }
        for (LoadOp op : ops) {
            if (op.source() instanceof LoadSource.RomAddress) {
                throw new IOException("ROM-backed LoadOp is not allowed by a mod-assets-only loader");
            }
        }
    }

    private void requireRomAvailable() throws IOException {
        if (rom == null) {
            throw new IOException("ROM-backed LoadOp is not allowed by a mod-assets-only loader");
        }
    }
}
