package com.openggf.data.compression;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;

import java.io.IOException;

/** A bounded ROM view or file buffer used for one archive inspection. */
final class KosinskiInspectionWindow {
    private static final int FILE_READ_SIZE = 4096;

    private final RomByteReader view;
    private final Rom rom;
    private final int source;
    private final int size;
    private int blockStart;
    private byte[] block;

    KosinskiInspectionWindow(Rom rom, int source, int size) throws IOException {
        this.rom = rom;
        this.source = source;
        this.size = size;
        this.view = rom.isInMemory() && rom.isOpen()
                ? RomByteReader.fromRom(rom).window(source, size) : null;
    }

    int size() {
        return size;
    }

    int readU8(int position) throws IOException {
        if (position < 0 || position >= size) {
            throw new IOException("Unexpected end of Kosinski module");
        }
        if (view != null) {
            return view.readU8(position);
        }
        // Asking for a file-backed ROM's shared reader would buffer the whole file.
        // Keep positional reads within the archive limit, including the last block.
        if (block == null || position < blockStart || position - blockStart >= block.length) {
            int count = Math.min(FILE_READ_SIZE, size - position);
            block = rom.readBytes((long) source + position, count);
            blockStart = position;
        }
        return block[position - blockStart] & 0xFF;
    }
}
