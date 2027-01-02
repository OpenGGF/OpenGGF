package com.openggf.game.soniccd.level;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.compression.NemesisReader;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdStagePayload;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One stage file as the main CPU sees it: the MMD is loaded at the start of 2M Word RAM
 * ({@code WORDRAM2M}, MMD header in Level/Initialization.asm:11-13), so a pointer inside the
 * stage resolves to {@code (pointer & $FFFFFF) - $200000}. Reads are bounded by the file.
 */
public final class CdStageImage {
    /** Start of 2M Word RAM on the main CPU, where SPX loads stage MMD files. */
    public static final int WORD_RAM = 0x200000;

    private final RomByteReader reader;
    private final CdReleaseVariant variant;
    private final CdStageCatalogue.Entry entry;
    private final DecodedArt art;

    /** A stand-alone byte reader for decoding probes, without any catalogue lookups. */
    public CdStageImage(byte[] bytes) {
        this(bytes, null, null);
    }

    /** Binds a detached stage copy to the same tables as a native program read. */
    public static CdStageImage forStage(byte[] bytes, CdStagePayload payload, CdReleaseVariant variant) {
        return new CdStageImage(bytes, variant, CdStageCatalogue.entry(payload, variant));
    }

    CdStageImage(byte[] bytes, CdReleaseVariant variant, CdStageCatalogue.Entry entry) {
        this(RomByteReader.fromBytes(Objects.requireNonNull(bytes, "bytes")), new DecodedArt(), variant, entry);
    }

    private CdStageImage(RomByteReader reader, DecodedArt art, CdReleaseVariant variant, CdStageCatalogue.Entry entry) {
        this.reader = reader;
        this.art = art;
        this.variant = variant;
        this.entry = entry;
    }

    /** Reloads share one immutable file and its regional tables, but have a new stage identity. */
    public CdStageImage freshView() {
        return new CdStageImage(reader, art, variant, entry);
    }

    public CdReleaseVariant variant() { return Objects.requireNonNull(variant, "Unbound stage image"); }
    public CdStageCatalogue.Entry entry() { return Objects.requireNonNull(entry, "Unbound stage image"); }
    public CdStagePayload payload() { return entry().payload(); }

    public int size() { return reader.size(); }

    /** File offset of a 24-bit main-CPU pointer into this stage. */
    public int offsetOf(int pointer) {
        int offset = (pointer & 0xFFFFFF) - WORD_RAM;
        if (offset < 0 || offset >= reader.size()) {
            throw new IllegalArgumentException(String.format("Pointer $%06X is outside the stage file", pointer & 0xFFFFFF));
        }
        return offset;
    }

    public int u8(int offset) { return reader.readU8(check(offset, 1)); }

    public int u16(int offset) { return reader.readU16BE(check(offset, 2)); }

    public int u32(int offset) { return reader.readU32BE(check(offset, 4)); }

    public byte[] slice(int offset, int length) {
        return reader.slice(check(offset, length), length);
    }

    /** The first sixteen colours of a stage's PaletteTable entry. */
    public byte[] paletteEntryFirstLine(int table, int id) {
        return slice(offsetOf(u32(table + id * 8)), com.openggf.level.Palette.PALETTE_SIZE_IN_ROM);
    }

    /** Each caller owns its bytes, including repeated section and object cues. */
    public byte[] nemesis(int offset) throws IOException {
        return art.read(reader, check(offset, 0));
    }

    // One immutable file can supply several independent section tile sets.
    // Bound both the bytes and the number of offsets, including empty streams.
    private static final class DecodedArt {
        private final Map<Integer, byte[]> byOffset = new HashMap<>();
        private int remaining = 256 * 1024;

        synchronized byte[] read(RomByteReader reader, int offset) throws IOException {
            byte[] cached = byOffset.get(offset);
            if (cached != null) return cached.clone();
            try (var channel = RomChannel.at(reader, offset)) {
                byte[] decoded = NemesisReader.decompress(channel);
                if (decoded.length <= remaining && byOffset.size() < 256) {
                    byOffset.put(offset, decoded.clone());
                    remaining -= decoded.length;
                }
                return decoded;
            }
        }
    }

    /** Reader whose addresses are file offsets, for the shared sprite-data loaders. */
    public RomByteReader reader() {
        return reader;
    }

    private int check(int offset, int length) {
        if (offset < 0 || length < 0 || offset > reader.size() - length) {
            throw new IllegalArgumentException("Read outside the stage file: " + offset + "+" + length);
        }
        return offset;
    }
}
