package com.openggf.data.compression;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestKosinskiWindowBoundaries {
    @Test
    void shortOffsetZeroCopiesFrom256BytesBackInBothDecoders() throws Exception {
        assertWindowCopy(256, false);
    }

    @Test
    void longOffsetZeroCopiesFrom8192BytesBackInBothDecoders() throws Exception {
        assertWindowCopy(8192, true);
    }

    @Test
    void fileInspectionsRefillWithoutBufferingTheRomOrMovingItsChannel(@TempDir Path directory)
            throws IOException {
        Stream stream = new Stream(5000);
        for (int i = 0; i < 4096; i++) stream.literal(i);
        stream.extended(0);
        int source = 7;
        byte[] bytes = ByteBuffer.allocate(0x20000).position(source).putShort((short) 4096)
                .put(stream.bytes()).array();
        Path file = Files.write(directory.resolve("archive.bin"), bytes);
        try (Rom rom = new Rom() {
            @Override
            public byte[] readAllBytes() {
                throw new AssertionError("Inspection must not buffer the whole file");
            }

            @Override
            public byte[] readBytes(long offset, int count) throws IOException {
                assertTrue(offset + count <= 0x4000, "read far beyond the terminator");
                return super.readBytes(offset, count);
            }
        }) {
            assertTrue(rom.open(file.toString()));
            rom.getFileChannel().position(3);
            assertEquals(new KosinskiReader.StandardArchiveInfo(stream.size, 4096),
                    KosinskiInspectionCache.inspectStandard(rom, source + 2));
            assertEquals(new KosinskiReader.ModuledArchiveInfo(stream.size + 2, 4096, 1),
                    KosinskiInspectionCache.inspectModuled(rom, source));
            assertEquals(3, rom.getFileChannel().position());
        }
    }

    @Test
    void onlyModuledInspectionStopsAtTheQuarterMiBWindowIncludingTheHeader() throws IOException {
        int limit = 0x40000;
        for (int length : new int[] {limit, limit + 1}) {
            Stream stream = new Stream(length);
            // Keep a single module open with the no-output command, then
            // finish with literals and a terminator at the chosen boundary.
            // Each group of eight commands occupies 26 bytes including its descriptor.
            int groups = (length - 2 - 2 - 3) / 26; // header, first descriptor, terminator
            for (int i = 0; i < groups * 8; i++) stream.extended(1);
            int literals = length - 2 - stream.size - 3;
            for (int i = 0; i < literals; i++) stream.literal(0x41);
            stream.extended(0);
            assertEquals(length, stream.size + 2);
            byte[] archive = ByteBuffer.allocate(length).putShort((short) literals)
                    .put(stream.bytes()).array();
            try (Rom rom = Rom.fromReader(RomByteReader.fromBytes(archive), "inspection boundary")) {
                assertEquals(new KosinskiReader.StandardArchiveInfo(length - 2, literals),
                        KosinskiInspectionCache.inspectStandard(rom, 2));
                if (length == limit) {
                    assertEquals(new KosinskiReader.ModuledArchiveInfo(length, literals, 1),
                            KosinskiInspectionCache.inspectModuled(rom, 0));
                } else {
                    var error = assertThrows(IOException.class,
                            () -> KosinskiInspectionCache.inspectModuled(rom, 0));
                    assertEquals("Unexpected end of Kosinski module", error.getMessage());
                }
            }
        }
    }

    @Test
    void overlappingMatchesCanReachButNotExceedOneMiBOfInspectedOutput() throws IOException {
        for (int extra : new int[] {0, 1}) {
            Stream stream = new Stream(0x4000);
            stream.literal(0x41);
            for (int i = 0; i < 4095; i++) stream.extended(255); // 256 bytes from distance one
            stream.extended(254 + extra);
            stream.extended(0);
            try (Rom rom = Rom.fromReader(RomByteReader.fromBytes(stream.bytes()), "output limit")) {
                if (extra == 0) {
                    assertEquals(new KosinskiReader.StandardArchiveInfo(stream.size, 0x100000),
                            KosinskiInspectionCache.inspectStandard(rom, 0));
                } else {
                    var error = assertThrows(IOException.class,
                            () -> KosinskiInspectionCache.inspectStandard(rom, 0));
                    assertEquals("Kosinski decompression exceeded maximum output size", error.getMessage());
                }
            }
        }
    }

    private static void assertWindowCopy(int history, boolean longMatch) throws Exception {
        Stream stream = new Stream(10000);
        byte[] expected = new byte[history + (longMatch ? 3 : 2)];
        for (int index = 0; index < history; index++) {
            expected[index] = (byte) (index + 17);
            stream.literal(expected[index]);
        }
        stream.bit(false);
        stream.bit(longMatch);
        if (longMatch) {
            stream.byteValue(0);
            stream.byteValue(1); // encoded offset 0, length 3
        } else {
            stream.bit(false);
            stream.bit(false); // length 2
            stream.byteValue(0);
        }
        for (int index = history; index < expected.length; index++) {
            expected[index] = expected[index - history];
        }
        stream.bit(false);
        stream.bit(true);
        stream.byteValue(0);
        stream.byteValue(0);
        stream.byteValue(0); // terminator
        byte[] encoded = stream.bytes();

        assertArrayEquals(expected, KosinskiReader.decompress(
                Channels.newChannel(new ByteArrayInputStream(encoded))), "synchronous decoder");
        try (var channel = RomChannel.at(RomByteReader.fromBytes(Arrays.copyOf(encoded, encoded.length + 16)), 0)) {
            assertArrayEquals(expected, KosinskiReader.decompress(channel), "buffered decoder");
            assertEquals(encoded.length, channel.position());
        }
        ResumableKosinskiDecoder decoder = new ResumableKosinskiDecoder(encoded);
        while (!decoder.complete()) decoder.step(31);
        assertArrayEquals(expected, decoder.output(), "resumable decoder");
        var info = KosinskiReader.inspectStandard(encoded, 0);
        assertEquals(expected.length, info.decompressedLength());
        try (Rom rom = Rom.fromReader(RomByteReader.fromBytes(encoded), "maximum distance")) {
            assertEquals(info, KosinskiInspectionCache.inspectStandard(rom, 0));
        }
    }

    /** Descriptor refill occurs immediately on consuming its sixteenth bit, as in KosDec. */
    private static final class Stream {
        private final byte[] bytes;
        private int size = 2;
        private int descriptor;
        private int bit;

        Stream(int capacity) { bytes = new byte[capacity]; }

        void literal(int value) {
            bit(true);
            byteValue(value);
        }

        void extended(int code) {
            bit(false);
            bit(true);
            byteValue(0xFF);
            byteValue(0xF8);
            byteValue(code);
        }

        void bit(boolean value) {
            if (value) bytes[descriptor + bit / 8] |= (byte) (1 << (bit % 8));
            if (++bit == 16) {
                descriptor = size;
                size += 2;
                bit = 0;
            }
        }

        void byteValue(int value) { bytes[size++] = (byte) value; }
        byte[] bytes() { return Arrays.copyOf(bytes, size); }
    }
}
