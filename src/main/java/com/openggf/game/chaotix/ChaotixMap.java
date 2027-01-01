package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import com.openggf.data.RomFingerprint;
import com.openggf.data.compression.EnigmaReader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Foreground cells used by the tether in the retail attractions and Isolated Island. */
final class ChaotixMap {
    // Both regional releases put the stage tables and their targets in the same ROM bank.
    private static final int LAYOUT_INDEX = 0x22E974;
    private static final int COLLISION_INDEX = 0x22F1AC;
    private static final int BOUNDS_INDEX = 0x2B4B74;
    private static final int LAST_STREAM = 0x01000000;
    private static final int SHARED = 0x02000000;
    private static final int BYTES_PER_BLOCK = 8 * 8 * 2;

    record Stage(int attraction, int level, int time) {
        Stage {
            if (attraction < 0 || attraction > 6 || level < 0 || level > 6 || (time & ~6) != 0) {
                throw new IllegalArgumentException("Invalid Chaotix stage selection");
            }
        }

        // GetStageDataIndex (main.asm:88255-88266). Each signed displacement is relative
        // to the word itself. Time of day is already a byte offset within the row.
        int offset() {
            return attraction * 56 + level * 8 + time;
        }

        int entry(RomByteReader rom, int table) {
            int slot = table + offset();
            return slot + rom.readS16BE(slot);
        }
    }

    // InitStageCamera and the two non-default entries in off_887FCA
    // (main.asm:13033-13047, 14251-14256, 14424-14427, 15030-15046).
    // Isolated Island 1 wraps vertically. Both axes wrap in the last two intro slots.
    record View(int x, int y, int wrapWidth, int wrapHeight, int left, int right, int top, int bottom) {
        static View read(RomByteReader rom, int bounds, Stage stage) {
            boolean both = stage.attraction == 6 && stage.level >= 5;
            boolean vertical = both || (stage.attraction == 5 && stage.level == 1);
            return new View(rom.readS16BE(bounds), rom.readS16BE(bounds + 2) - 8,
                    both ? rom.readU8(bounds + 4) << 7 : 0,
                    vertical ? rom.readU8(bounds + 5) << 7 : 0,
                    rom.readU16BE(bounds + 8), rom.readU16BE(bounds + 6),
                    rom.readU16BE(bounds + 12), rom.readU16BE(bounds + 10));
        }
    }

    private final View view;
    private final int columns;
    private final int rowMask;
    private final RomByteReader layout;
    private final RomByteReader blocks;
    private final RomByteReader shapes;
    private final RomByteReader excluded;

    private ChaotixMap(View view, int columns, int rows, RomByteReader layout, RomByteReader blocks,
                       RomByteReader shapes, RomByteReader excluded) throws IOException {
        if (columns <= 0 || rows <= 0 || Integer.bitCount(columns) != 1 || Integer.bitCount(rows) != 1
                || layout.size() == 0 || layout.size() % columns != 0
                || blocks.size() % BYTES_PER_BLOCK != 0 || shapes.size() != 2048 || excluded.size() != 32) {
            throw new IOException("Invalid Chaotix foreground dimensions");
        }
        for (int cell = 0; cell < layout.size(); cell++) {
            if (layout.readU8(cell) >= blocks.size() / BYTES_PER_BLOCK) {
                throw new IOException("Missing Chaotix block at cell " + cell);
            }
        }
        this.view = view;
        this.columns = columns;
        this.rowMask = rows - 1;
        this.layout = layout;
        this.blocks = blocks;
        this.shapes = shapes;
        this.excluded = excluded;
    }

    static ChaotixMap read(RomByteReader rom, Stage stage) throws IOException {
        int bounds = pointer(rom, stage.entry(rom, BOUNDS_INDEX));
        int banks = pointer(rom, stage.entry(rom, COLLISION_INDEX));
        int table = stage.entry(rom, LAYOUT_INDEX);

        // loc_8B1AF4 through loc_8B1B7C (main.asm:87661-87725). A group may contain
        // several Enigma streams. Bit 25 on its last pointer reuses it for the other plane.
        // Skip the visual 16x16 definitions. Their pattern numbers do not affect collision.
        int blockTable = nextLayer(rom, table);
        int layoutTable = nextLayer(rom, blockTable);
        var blocks = new ByteArrayOutputStream();
        int slot = blockTable;
        do {
            blocks.writeBytes(decode(rom, slot));
            slot += 4;
        } while ((rom.readU32BE(slot - 4) & LAST_STREAM) == 0);
        // sub_88940A sets wrap masks independently of the decoded length. Botanic Base 3
        // stores 33 rows. The Y mask addresses only the first 32.
        // LoadStageCollision copies two consecutive, independent 1 KiB shape banks.
        return new ChaotixMap(View.read(rom, bounds, stage), rom.readU8(bounds + 4), rom.readU8(bounds + 5),
                RomByteReader.fromBytes(decode(rom, layoutTable)), RomByteReader.fromBytes(blocks.toByteArray()),
                rom.window(banks, 2048), rom.window(0x228B8E, 32));
    }

    private static int nextLayer(RomByteReader rom, int table) throws IOException {
        int next = endOfGroup(rom, table);
        return (rom.readU32BE(next - 4) & SHARED) != 0 ? next : endOfGroup(rom, next);
    }

    private static int endOfGroup(RomByteReader rom, int slot) throws IOException {
        while (slot <= rom.size() - 4) {
            pointer(rom, slot);
            if ((rom.readU32BE(slot) & LAST_STREAM) != 0) return slot + 4;
            slot += 4;
        }
        throw new IOException("Unterminated Chaotix stage data");
    }

    private static byte[] decode(RomByteReader rom, int slot) throws IOException {
        try (var input = RomChannel.at(rom, pointer(rom, slot))) {
            return EnigmaReader.decompress(input);
        }
    }

    static int pointer(RomByteReader rom, int slot) throws IOException {
        // $900000..$9FFFFF in bank 2 is at file offsets $200000..$2FFFFF.
        int address = rom.readU32BE(slot) & 0xFFFFFF;
        if (address < 0x900000 || address >= 0xA00000 || address - 0x700000 >= rom.size()) {
            throw new IOException("No mapped stage data at $" + Integer.toHexString(slot));
        }
        return address - 0x700000;
    }

    record Visuals(RomByteReader patterns, RomByteReader background, int width, int height) {}

    // The island shares the 16x16 patterns and 128x128 blocks between
    // both planes. The background has its own small, repeating layout.
    static Visuals visuals(RomByteReader rom, Stage stage) throws IOException {
        int table = stage.entry(rom, LAYOUT_INDEX);
        int layoutTable = nextLayer(rom, nextLayer(rom, table));
        int bounds = pointer(rom, stage.entry(rom, BOUNDS_INDEX));
        return new Visuals(RomByteReader.fromBytes(decode(rom, table)),
                RomByteReader.fromBytes(decode(rom, layoutTable + 4)),
                rom.readU8(bounds + 18), rom.readU8(bounds + 19));
    }

    View view() {
        return view;
    }

    String fingerprint() {
        var data = RomByteReader.concat(shapes, blocks, layout);
        return RomFingerprint.of(data.slice(0, data.size())).sha1Hex();
    }

    // sub_8F5458 (main.asm:115817-115838). The foreground is shared with the tether.
    int descriptor(int x, int y) {
        int cell = ((y >> 7) & rowMask) * columns + ((x >> 7) & (columns - 1));
        if (cell >= layout.size()) return 0;
        return cell(layout.readU8(cell), x, y);
    }

    int cell(int block, int x, int y) {
        int offset = block * BYTES_PER_BLOCK + (y & 0x70) + ((x >> 3) & 0xE);
        return blocks.readU16BE(offset);
    }

    int shape(int descriptor, boolean alternate) {
        return shapes.readU8((alternate ? 1024 : 0) + (descriptor & 0x3FF));
    }

    // sub_928B3E (main.asm:122458-122494). Only full solidity on the selected path
    // can catch the band. A set bit in byte_928B8E specifically excludes that shape.
    boolean catches(int x, int y, boolean alternate) {
        int descriptor = descriptor(x, y);
        int mask = alternate ? 0x3000 : 0xC000;
        if ((descriptor & mask) != mask) return false;
        int shape = shape(descriptor, alternate);
        return (excluded.readU8(shape >>> 3) & (1 << (shape & 7))) == 0;
    }
}
