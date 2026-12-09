package com.openggf.data.compression;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomChannel;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestKosinskiNemesisEnigmaChannels {
    @Test
    void eachDecoderLeavesTheFollowingBytesUnread() throws IOException {
        assertStream("05007f000000", "7f", KosinskiReader::decompress);
        assertStream("01001234000003f8", "1234", EnigmaReader::decompress);
        assertStream("0000", "", NemesisReader::decompress);
        assertStream("0001827100ff0000", "22".repeat(32), NemesisReader::decompress);
    }

    @Test
    void moduledKosinskiRestartsHistoryAndTruncatesOnlyTheFinalOutput() throws IOException {
        // The first module emits 0x7f. The next starts with a two-byte copy from offset -1.
        String modules = "05007f000000" + "00".repeat(10) + "2000ff000000";
        for (int size : new int[] {2, 3}) {
            byte[] archive = bytes("aa000" + size + modules);
            byte[] expected = bytes(size == 2 ? "7f00" : "7f0000");
            assertArrayEquals(expected, KosinskiReader.decompressModuled(archive, 1));
            assertArrayEquals(expected, KosinskiReader.decompressModuled(RomByteReader.fromBytes(archive), 1));
        }
    }

    @Test
    void malformedNemesisCodeLeavesTheFollowingBytesUnread() throws IOException {
        var source = RomByteReader.fromBytes(bytes("0001ff00ab"));
        try (var channel = RomChannel.at(source, 0)) {
            IOException failure = assertThrows(IOException.class, () -> NemesisReader.decompress(channel));
            assertEquals("Nemesis decode error: invalid code length at prefix 0x00", failure.getMessage());
            assertEquals(4, channel.position());
        }
    }

    @Test
    void truncatedInputsRetainEofFailureAndPosition() throws IOException {
        assertTruncated("05007f0000", KosinskiReader::decompress);
        assertTruncated("01001234000003", EnigmaReader::decompress);
        assertTruncated("0001827100ff00", NemesisReader::decompress);
    }

    private static void assertStream(String compressed, String decoded, Decoder decoder) throws IOException {
        byte[] input = bytes("beef" + compressed + "abcd");
        int end = input.length - 2;
        try (var channel = RomChannel.at(RomByteReader.fromBytes(input), 2)) {
            assertArrayEquals(bytes(decoded), decoder.decode(channel));
            assertEquals(end, channel.position());
        }
        var stream = new ByteArrayInputStream(input, 2, input.length - 2);
        try (var channel = Channels.newChannel(stream)) {
            assertArrayEquals(bytes(decoded), decoder.decode(channel));
            assertEquals(2, stream.available());
            assertEquals(1, channel.read(ByteBuffer.allocate(1)));
        }
    }

    private static void assertTruncated(String compressed, Decoder decoder) throws IOException {
        byte[] input = bytes(compressed);
        try (var channel = RomChannel.at(RomByteReader.fromBytes(input), 0)) {
            IOException failure = assertThrows(IOException.class, () -> decoder.decode(channel));
            assertEquals("Unexpected end of input data", failure.getMessage());
            assertEquals(input.length, channel.position());
        }
    }

    private static byte[] bytes(String hex) {
        return HexFormat.of().parseHex(hex);
    }

    @FunctionalInterface
    private interface Decoder {
        byte[] decode(ReadableByteChannel channel) throws IOException;
    }
}
