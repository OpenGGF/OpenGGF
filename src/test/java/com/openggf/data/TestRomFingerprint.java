package com.openggf.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TestRomFingerprint {
    @Test
    void hashesOnlyTheLogicalWindowAcrossUnevenPartsAndAnEmptyTail() throws Exception {
        byte[] bytes = new byte[65573];
        new Random(42).nextBytes(bytes);
        RomByteReader whole = RomByteReader.fromBytes(bytes);
        RomByteReader joined = RomByteReader.concat(whole.window(0, 8191),
                RomByteReader.concat(whole.window(8191, 1), whole.window(8192, 19)),
                whole.window(8211, bytes.length - 8211));

        for (int length : new int[] { 0, 1, 8191, 8192, 8193, bytes.length - 20 }) {
            RomByteReader view = joined.window(13, length);
            byte[] expected = Arrays.copyOfRange(bytes, 13, 13 + length);
            assertEquals(RomFingerprint.of(expected), RomFingerprint.fromReader(view));
            assertEquals(sha256(expected), RomFingerprint.sha256(view));
            try (Rom rom = Rom.fromReader(view, "window")) {
                assertEquals(sha256(expected), RomFingerprint.sha256(rom));
            }
        }
    }

    @Test
    void filePinReadsCurrentBytesWithoutMovingTheChannelOrReusingASnapshot(@TempDir Path directory)
            throws Exception {
        byte[] bytes = new byte[65537];
        new Random(17).nextBytes(bytes);
        Path file = Files.write(directory.resolve("test.gen"), bytes);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(file.toString()));
            rom.getFileChannel().position(7);
            String first = sha256(bytes);
            assertEquals(first, RomFingerprint.sha256(rom));
            RomByteReader snapshot = RomByteReader.fromRom(rom);
            bytes[bytes.length - 1] ^= 1;
            Files.write(file, bytes);
            assertEquals(sha256(bytes), RomFingerprint.sha256(rom));
            assertEquals(first, RomFingerprint.sha256(snapshot));
            assertEquals(7, rom.getFileChannel().position());

            Files.write(file, Arrays.copyOf(bytes, bytes.length - 1));
            assertEquals(assertThrows(IOException.class, rom::readAllBytes).getMessage(),
                    assertThrows(IOException.class, () -> RomFingerprint.sha256(rom)).getMessage());
            assertEquals(7, rom.getFileChannel().position());
            rom.close();
            assertThrows(IOException.class, () -> RomFingerprint.sha256(rom));
            assertTrue(rom.open(Files.createFile(directory.resolve("empty.gen")).toString()));
            assertEquals(sha256(new byte[0]), RomFingerprint.sha256(rom));
        }
    }

    @Test
    void adaptersRetainTheirOwnLogicalBytesAndFailures() throws Exception {
        byte[] bytes = new byte[20001];
        new Random(23).nextBytes(bytes);
        var reader = new RomByteReader(new byte[0]) {
            @Override public int size() { return bytes.length; }
            @Override public byte[] slice(int addr, int len) {
                assertTrue(len < bytes.length, "an adapter should only have to supply one block at a time");
                return Arrays.copyOfRange(bytes, addr, addr + len);
            }
        };
        assertEquals(RomFingerprint.of(bytes), RomFingerprint.fromReader(reader));
        assertEquals(sha256(bytes), RomFingerprint.sha256(reader));
        IOException failure = new IOException("unavailable cartridge");
        try (Rom rom = new Rom() {
            @Override public byte[] readAllBytes() throws IOException { throw failure; }
        }) {
            assertSame(failure, assertThrows(IOException.class, () -> RomFingerprint.sha256(rom)));
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
