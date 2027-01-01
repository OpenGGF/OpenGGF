package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Read sparse, indexed sprite art directly from the selected 32X cartridge. */
final class ChaotixSpriteBank {
    private static final int SHEETS = 0xA0000;
    private static final int PALETTES = 0xA0200;
    private static final int STAGE_PALETTES = 0xA0210;

    record Span(int x, int y, byte[] pixels) {}

    private final RomByteReader rom;
    private final Map<Integer, List<Span>> cache = new HashMap<>();

    ChaotixSpriteBank(RomByteReader rom) {
        this.rom = rom;
    }

    List<Span> frame(int sheet, int number) throws IOException {
        if (sheet < 0 || sheet >= 128 || number < 0 || number > 255) {
            throw new IOException("Invalid sprite index " + sheet + "/" + number);
        }
        int offset = pointer(pointer(SHEETS + sheet * 4) + number * 4);
        var spans = cache.get(offset);
        if (spans == null) {
            spans = decode(rom, offset);
            cache.put(offset, spans);
        }
        return spans;
    }

    private int pointer(int entry) throws IOException {
        int offset = rom.readU32BE(entry) - 0x02000000;
        if (offset < 0 || offset > rom.size() - 10) {
            throw new IOException("No sprite data at $" + Integer.toHexString(entry));
        }
        return offset;
    }

    // LoadGlobalMarsPalettes and the stage-specific list. These displacements
    // use the table base, unlike the foreground index. Zero stays transparent.
    int[] palette(ChaotixMap.Stage stage) throws IOException {
        int[] offsets = new int[128];
        loadPalette(offsets, PALETTES);
        int key = stage.offset();
        loadPalette(offsets, STAGE_PALETTES + rom.readS16BE(STAGE_PALETTES + key));
        return offsets;
    }

    private void loadPalette(int[] offsets, int pos) throws IOException {
        for (int i = 0; i < offsets.length; i++, pos += 2) {
            int sheet = rom.readU8(pos);
            if (sheet == 255) return;
            if (sheet >= offsets.length) throw new IOException("Invalid palette slot");
            offsets[sheet] = rom.readU8(pos + 1) - 1;
        }
        throw new IOException("Unterminated sprite palette list");
    }

    // Obj2_0094 (main.asm:40629-40670) sets up a sky made of two-colour
    // horizontal bands before drawing its pieces. Both tables in this part
    // of the fixed bank move by $86 in the verified European revision.
    boolean hasSky(int sprite) {
        int index = 0x1581A + regionalOffset();
        int address = sprite & 0xFFFFFF;
        for (int i = 0; i < 20; i++) {
            if (rom.readU32BE(index + i * 4) == address) return true;
        }
        return false;
    }

    // sub_895C50 selects the list. SH2Program+$3054 fills the remaining
    // rows with index zero after the last run.
    byte[] sky(ChaotixMap.Stage stage, int height) throws IOException {
        int table = 0x15C6A + regionalOffset();
        int p = rom.readU32BE(table + 2 * stage.time()) - 0x700000;
        int bands = rom.readU16BE(p);
        int pos = 0;
        byte[] output = new byte[height * ChaotixRaster.WIDTH];
        for (int i = 0; i < bands && pos < output.length; i++) {
            int rows = rom.readU16BE(p + 2);
            int pair = rom.readU16BE(p + 4);
            if (rows == 0) throw new IOException("Empty sky band");
            int stop = Math.min(output.length, pos + rows * ChaotixRaster.WIDTH);
            while (pos < stop) {
                output[pos++] = (byte) (pair >>> 8);
                output[pos++] = (byte) pair;
            }
            p += 4;
        }
        return output;
    }

    int regionalOffset() {
        return rom.readU8(0x1F0) == 'A' ? 0x86 : 0;
    }

    // SH2Program+$75A..$882. Plain frames start with an eight-byte bounding
    // box. Packed frames also specify the expanded byte count and bit widths.
    // Both use exclusive right edges and an equal-X pair as the end marker.
    static List<Span> decode(RomByteReader rom, int pos) throws IOException {
        try {
            return rom.readU8(pos + 2) == 0x42 ? packed(rom, pos) : plain(rom, pos + 8);
        } catch (IndexOutOfBoundsException e) {
            throw new IOException("Truncated sprite at $" + Integer.toHexString(pos), e);
        }
    }

    private static List<Span> plain(RomByteReader rom, int pos) throws IOException {
        var spans = new ArrayList<Span>();
        int limit = pos + 0xFFFF;
        while (pos < limit) {
            int x = (byte) rom.readU8(pos);
            int end = (byte) rom.readU8(pos + 1);
            if (x == end) return List.copyOf(spans);
            if (end < x) throw new IOException("Inverted sprite span");
            int y = (byte) rom.readU8(pos + 2);
            spans.add(new Span(x, y, rom.slice(pos + 4, end - x)));
            pos += 4 + end - x;
        }
        throw new IOException("Unterminated plain sprite");
    }

    private static List<Span> packed(RomByteReader rom, int pos) throws IOException {
        int remaining = rom.readU16BE(pos) - 10;
        int xMin = (byte) rom.readU8(pos + 3), xBits = rom.readU8(pos + 4);
        int yMin = (byte) rom.readU8(pos + 5), yBits = rom.readU8(pos + 6);
        int base = rom.readU8(pos + 7), colourBits = rom.readU8(pos + 8);
        if (xBits > 8 || yBits > 8 || colourBits > 8) throw new IOException("Invalid sprite bit width");
        var bits = new Bits(rom, pos + 9);
        int xMax = xMin + bits.read(xBits);
        int yMax = yMin + bits.read(yBits);
        var spans = new ArrayList<Span>();
        while (true) {
            int x = xMin + bits.read(xBits);
            int end = xMin + bits.read(xBits);
            if (x == end) {
                if (remaining != 0) throw new IOException("Invalid packed sprite length");
                return List.copyOf(spans);
            }
            int y = yMin + bits.read(yBits);
            remaining -= 4 + end - x;
            if (x > end || end > xMax || y > yMax || remaining < 0) {
                throw new IOException("Invalid packed sprite span");
            }
            var pixels = new byte[end - x];
            for (int i = 0; i < pixels.length; i++) pixels[i] = (byte) (base + bits.read(colourBits));
            spans.add(new Span(x, y, pixels));
        }
    }

    private static final class Bits {
        private final RomByteReader rom;
        private int cursor;
        private int bits;
        private int available;

        Bits(RomByteReader rom, int offset) {
            this.rom = rom;
            cursor = offset;
        }

        int read(int width) {
            if (available < width) {
                bits = (bits << 8) | rom.readU8(cursor++);
                available += 8;
            }
            available -= width;
            return (bits >>> available) & ((1 << width) - 1);
        }
    }
}
