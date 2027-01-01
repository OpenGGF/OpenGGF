package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;

import java.io.IOException;

/** CracDec. The header counts groups of eight tokens and chooses the length field width. */
final class CrackersArtReader {
    private CrackersArtReader() {}

    static int read(RomByteReader rom, int address, byte[] destination) throws IOException {
        if (address < 0 || address > rom.size() - 2) throw new IOException("Missing compressed art header");
        int header = rom.readU16BE(address);
        int groups = 1 + (header & 0x3FFF);
        int bits = 4 - (header >>> 14);
        int mask = (1 << bits) - 1;
        int size = 0;
        address += 2;
        if (groups > (rom.size() - address) / 9) throw new IOException("Truncated compressed art");
        for (int group = 0; group < groups; group++) {
            int flags = rom.readU8(address++);
            for (int flag = 128; flag != 0; flag >>= 1) {
                int token = rom.readU8(address++);
                if ((flags & flag) == 0) {
                    if (size == destination.length) throw new IOException("Oversized art literal");
                    destination[size++] = (byte) token;
                } else {
                    int source = size - 1 - (token >>> bits);
                    int end = size + (token & mask) + 2;
                    if (source < 0 || end > destination.length) throw new IOException("Invalid art back-reference");
                    while (size < end) destination[size++] = destination[source++];
                }
            }
        }
        return size;
    }

    // sub_86BA copies the listed number of complete patterns. The final
    // group can have padding, and the first Rainbow stream is short. None
    // of the Rainbow map's tile references reach those unused trailing tiles.
    static void field(CrackersArtwork art, int address) throws IOException {
        var rom = art.rom;
        int count = 1 + rom.readU16BE(address);
        address += 2;
        byte[] buffer = new byte[0x10000];
        for (int i = 0; i < count; i++) {
            int tile = rom.readU16BE(address) / 32;
            int length = rom.readU16BE(address + 2) * 32;
            if (length > buffer.length - tile * 32) throw new IOException("Invalid field tile count");
            address += 4;
            int groups = 1 + (rom.readU16BE(address) & 0x3FFF);
            read(rom, address, buffer);
            art.install(tile, java.util.Arrays.copyOf(buffer, length));
            // Each field background uses the first cleared pattern past
            // its upload for empty cells ($4CF on Rainbow, $446 on Electric).
            if (i + 1 == count && tile + length / 32 < art.patterns.length) {
                art.patterns[tile + length / 32] = new com.openggf.level.Pattern();
            }
            address += 2 + groups * 9;
        }
    }
}
