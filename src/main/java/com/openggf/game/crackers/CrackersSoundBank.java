package com.openggf.game.crackers;

import com.openggf.audio.smps.DacData;
import com.openggf.data.RomByteReader;
import com.openggf.data.compression.DcmDecoder;

import java.util.HashMap;
import java.util.Map;

/**
 * Tables in the uncompressed driver image (Z80_Driver at $51EC).
 * These are offsets in the user's cartridge. No stock ROM, file name or
 * extracted sound asset is involved.
 */
final class CrackersSoundBank {
    static final int FIRST = 0x81, LAST = 0x86;
    private static final int DRIVER = 0x51EC;
    private final RomByteReader rom;
    record Program(byte[] data, int address) {}

    final Map<Integer, byte[]> psg, modulation;
    final DacData samples;

    CrackersSoundBank(RomByteReader rom) {
        this.rom = rom;
        // $0366 and $0E66 share twelve volume envelopes. $0411
        // selects one of ten modulation envelopes, also one-based.
        psg = envelopes(0xF74, 12, 0x1010);
        modulation = envelopes(0x1010, 10, 0x114D);
        samples = readSamples();
    }

    private int word(int offset) {
        return rom.readU8(DRIVER + offset) | rom.readU8(DRIVER + offset + 1) << 8;
    }

    private Map<Integer, byte[]> envelopes(int table, int count, int end) {
        var result = new HashMap<Integer, byte[]>();
        for (int i = count; i > 0; i--) {
            int start = word(table + 2 * (i - 1));
            result.put(i, rom.slice(DRIVER + start, end - start));
            end = start;
        }
        return result;
    }

    private static int address(int bank, int pointer) {
        return bank * 0x8000 + (pointer & 0x7FFF);
    }

    // $0557 selects a bank byte and a little-endian song pointer.
    Program song(int id) {
        if (id < FIRST || id > LAST) throw new IllegalArgumentException("No music for command " + id);
        int index = id - FIRST;
        int bank = rom.readU8(DRIVER + 0x114D + index);
        int pointer = word(0x1153 + index * 2);
        return new Program(rom.slice(address(bank, pointer), 0x10000 - pointer), pointer);
    }

    // $005B. Rate, bank, compressed byte length and pointer. Three
    // entries select the same sample at different pitches. The delta
    // table at $0F64 matches the engine's high-nibble-first decoder.
    private DacData readSamples() {
        var clips = new HashMap<Integer, byte[]>();
        var mapping = new HashMap<Integer, DacData.DacEntry>();
        var decoder = new DcmDecoder();
        for (int i = 0; i < 7; i++) {
            int entry = word(0x11DE + i * 2);
            int rate = rom.readU8(DRIVER + entry);
            int bank = rom.readU8(DRIVER + entry + 1);
            int address = address(bank, word(entry + 4));
            clips.computeIfAbsent(address, key -> decoder.decode(rom.slice(key, word(entry + 2))));
            mapping.put(FIRST + i, new DacData.DacEntry(address, rate));
        }
        return new DacData(clips, mapping, 297);
    }
}
