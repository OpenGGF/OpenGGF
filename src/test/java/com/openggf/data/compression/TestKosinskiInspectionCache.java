package com.openggf.data.compression;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestKosinskiInspectionCache {
    // Literal, short and long copies, extended copy, no-output command, terminator.
    private static final String MATCHES = "5915" + "41" + "ff" + "ffff" + "fff8ff" + "000001" + "000000";
    // Descriptor refill precedes the sixteenth literal.
    private static final String REFILL = "ffff" + "42".repeat(15) + "020043000000";
    private static final String MODULES = "1001" + MATCHES + "7e" + REFILL;

    @Test
    void inspectsAcrossEverySeamAndStopsAtTheFinalTerminator() throws IOException {
        byte[] bytes = HexFormat.of().parseHex("aabbcc" + MODULES + "deadbeef");
        var whole = RomByteReader.fromBytes(bytes);
        var standard = KosinskiReader.inspectStandard(bytes, 5);
        var moduled = KosinskiReader.inspectModuled(bytes, 3);
        assertEquals(new KosinskiReader.StandardArchiveInfo(15, 271), standard);
        assertEquals(new KosinskiReader.ModuledArchiveInfo(41, 0x1001, 2), moduled);

        for (int seam = 1; seam < bytes.length; seam++) {
            var joined = RomByteReader.concat(whole.window(0, seam), whole.window(seam, bytes.length - seam));
            try (Rom rom = Rom.fromReader(joined, "logical ROM")) {
                var direct = KosinskiInspectionCache.inspectStandard(rom, 5);
                var modules = KosinskiInspectionCache.inspectModuled(rom, 3);
                assertEquals(standard, direct);
                assertEquals(moduled, modules);
                assertSame(direct, KosinskiInspectionCache.inspectStandard(rom, 5));
                assertSame(modules, KosinskiInspectionCache.inspectModuled(rom, 3));
            }
        }
    }

    @Test
    void rejectsEveryTruncationEvenWithMoreBytesBehindTheView() {
        var whole = RomByteReader.fromBytes(HexFormat.of().parseHex(MODULES));
        for (int end = 0; end < whole.size(); end++) {
            try (Rom rom = Rom.fromReader(whole.window(0, end), "truncated")) {
                assertThrows(IOException.class, () -> KosinskiInspectionCache.inspectModuled(rom, 0));
                assertThrows(IOException.class, () -> KosinskiInspectionCache.inspectStandard(rom, 18));
            }
        }
    }

    @Test
    void aBackreferenceCannotReachIntoThePreviousModule() {
        byte[] bytes = HexFormat.of().parseHex("1001" + MATCHES + "00" + "2000ff000000");
        try (Rom rom = Rom.fromReader(RomByteReader.fromBytes(bytes), "bad history")) {
            var failure = assertThrows(IOException.class, () -> KosinskiInspectionCache.inspectModuled(rom, 0));
            assertEquals("Kosinski backreference precedes output", failure.getMessage());
            assertThrows(IOException.class, () -> KosinskiInspectionCache.inspectStandard(rom, 18));
        }
    }

    @Test
    void resumableDecoderStillOwnsItsBytesAndRestoresOverlappingCopies() throws IOException {
        byte[] input = HexFormat.of().parseHex(MATCHES);
        var decoder = new ResumableKosinskiDecoder(input);
        Arrays.fill(input, (byte) 0);
        assertEquals(new DecoderStepResult(1, 1, 3, false), decoder.step(1));
        var restored = ResumableKosinskiDecoder.fromSnapshot(decoder.snapshot());
        assertEquals(new DecoderStepResult(5, 270, 15, true), restored.step(5));
        byte[] expected = new byte[271];
        Arrays.fill(expected, (byte) 'A');
        assertArrayEquals(expected, restored.output());
    }

    @Test
    void emptyAndWrappedHeadersUseTheDeclaredSizeAndNeverCopyTheRomSuffix() throws IOException {
        byte[] bytes = HexFormat.of().parseHex("0000a000" + (MATCHES + "00").repeat(8));
        var reader = new RomByteReader(bytes) {
            @Override
            public byte[] slice(int address, int length) {
                throw new AssertionError("Inspection must not materialise a ROM slice");
            }
        };
        try (Rom rom = Rom.fromReader(reader, "archive headers")) {
            assertEquals(new KosinskiReader.ModuledArchiveInfo(2, 0, 0),
                    KosinskiInspectionCache.inspectModuled(rom, 0));
            assertEquals(new KosinskiReader.ModuledArchiveInfo(129, 0x8000, 8),
                    KosinskiInspectionCache.inspectModuled(rom, 2));
            assertEquals(new KosinskiReader.StandardArchiveInfo(15, 271),
                    KosinskiInspectionCache.inspectStandard(rom, 4));
        }
    }

    @Test
    void missesOnAClosedViewReportTheRomReadFailure() {
        Rom rom = Rom.fromReader(RomByteReader.fromBytes(HexFormat.of().parseHex(MODULES)), "archive");
        rom.close();
        var failure = assertThrows(IOException.class, () -> rom.readBytes(0, 2));
        assertEquals(failure.getMessage(), assertThrows(IOException.class,
                () -> KosinskiInspectionCache.inspectStandard(rom, 2)).getMessage());
        assertEquals(failure.getMessage(), assertThrows(IOException.class,
                () -> KosinskiInspectionCache.inspectModuled(rom, 0)).getMessage());
    }

    @Test
    void rejectsSourcesWithoutRoomForTheFirstWord() {
        byte[] bytes = HexFormat.of().parseHex(MODULES);
        try (Rom rom = Rom.fromReader(RomByteReader.fromBytes(bytes), "source bounds")) {
            for (int source : new int[] {-1, bytes.length - 1, Integer.MAX_VALUE}) {
                assertThrows(IOException.class, () -> KosinskiInspectionCache.inspectStandard(rom, source));
                assertThrows(IOException.class, () -> KosinskiInspectionCache.inspectModuled(rom, source));
            }
        }
    }
}
