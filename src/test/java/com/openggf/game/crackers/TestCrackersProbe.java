package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.game.chaotix.ChaotixInspector;
import com.openggf.game.common.LinkedCartridge;
import com.openggf.level.CollisionMode;
import com.openggf.physics.TrigLookupTable;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestCrackersProbe {
    @Test
    void recognisesOnlyThePinnedImagesBeforeReadingOffsets() throws IOException {
        assertEquals(LinkedCartridge.Revision.CRACKERS, LinkedCartridge.Revision.identify(new RomFingerprint(
                0x100000, "7fada88d", "05f460a6ebbc1f86eb40b5f762083a59fb29f3e2")));
        var ntsc = LinkedCartridge.Revision.identify(new RomFingerprint(
                0x300000, "d0b0b842", "0c2fff7bc79ed26507c08ac47464c3af19f7ced7"));
        var pal = LinkedCartridge.Revision.identify(new RomFingerprint(
                0x300000, "41d63572", "5c1a2e327a656217604d4bae7e141764a7e59922"));
        // The two 3 MiB releases have the same serial. Only the link table moved here.
        assertEquals(0x11B06, ntsc.pull);
        assertEquals(0x11B18, pal.pull);
        assertEquals(ntsc.sine, pal.sine);
        assertEquals(ntsc.profiles, pal.profiles);
        byte[] fake = new byte[0x100000];
        ByteBuffer.wrap(fake).position(0x120).put("SONIC STUDIUM".getBytes(StandardCharsets.US_ASCII));
        IOException error = assertThrows(IOException.class,
                () -> CrackersInspector.inspect(new ByteArrayInputStream(fake), null));
        assertTrue(error.getMessage().contains("Unrecognised ROM"));
        assertThrows(IOException.class,
                () -> CrackersInspector.inspect(new ByteArrayInputStream(new byte[0x300001]), null));
    }

    @Test
    void readsSeparateArtBasesAndMapsBothShapeBanksToTheCorrectModeBits() throws IOException {
        var layers = read(example());
        var fg = layers.foreground();
        assertEquals(2, fg.stride());
        assertEquals(1, fg.rows()); // Header capacity is two rows.
        assertSame(fg.blocks()[1], fg.blockAt(0, 0));
        assertSame(fg.blocks()[0], fg.blockAt(1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> fg.blockAt(0, 1));
        assertEquals(1, fg.patternCount());
        assertEquals(0x22, fg.art()[31]);
        assertEquals(0x2040, fg.chunks()[0].getPatternDesc(1, 1).get());
        var desc = fg.blockAt(0, 0).getChunkDesc(7, 7);
        assertTrue(desc.getHFlip() && desc.getVFlip());
        assertEquals(CollisionMode.TOP_SOLID, desc.getSecondaryCollisionMode());
        assertEquals(0x91, fg.chunks()[desc.getChunkIndex()].getSolidTileAltIndex());
        assertEquals(CollisionMode.NO_COLLISION, desc.getPrimaryCollisionMode());
        assertEquals(0x21, fg.chunks()[desc.getChunkIndex()].getSolidTileIndex());
        assertEquals(new CrackersInspector.Paths(1, 1, 128, 0), CrackersInspector.paths(fg));
        var bg = layers.background();
        assertEquals(0x2041, bg.chunks()[0].getPatternDesc(0, 0).get());
        assertEquals(new CrackersInspector.Paths(1, 0, 0, 0), CrackersInspector.paths(bg));
        // 2048 bank bytes, then each plane's 4 pattern words, 128 chunk words and two layout IDs.
        assertEquals("6C322C872DEA3F3B4ABFE0ED198CE65922EB22D7", CrackersInspector.mapSha1(layers));
    }

    @Test
    void highShapeIdsToggleCollisionFlipsWithoutChangingThePicture() throws IOException {
        var rom = example();
        int banks = rom.getInt(FG_TABLE + 12);
        rom.put(banks, (byte) 0xFF).put(banks + 0x400, (byte) 0xF0);
        var fg = read(rom).foreground();
        var desc = fg.blockAt(0, 0).getChunkDesc(0, 0);
        assertEquals(0xC00, CrackersStage.collisionFlips(desc, 0xEF));
        assertEquals(0x800, CrackersStage.collisionFlips(desc, 0xF0));
        assertEquals(0x400, CrackersStage.collisionFlips(desc, 0xFF));
        assertEquals(new CrackersInspector.Paths(1, 1, 128, 128), CrackersInspector.paths(fg));
        assertTrue(desc.getHFlip() && desc.getVFlip());
    }

    @Test
    void boundsEachCompressedStreamAndValidatesTheReferenceChain() {
        var truncated = example();
        truncated.putInt(FG_TABLE + 4, truncated.getInt(FG_TABLE) + 6); // Header with no packets
        assertThrows(IOException.class, () -> read(truncated));
        var invalidStride = example().put(0x9C2C, (byte) 0);
        assertThrows(IOException.class, () -> read(invalidStride));
        var invalidBanks = example().putInt(FG_TABLE + 12, -1);
        assertThrows(IOException.class, () -> read(invalidBanks));
        assertBadReference(0, 1, "pattern 65");
        assertBadReference(4, 1, "chunk 1");
        assertBadReference(8, 0x8000, "block 128");
    }

    private static void assertBadReference(int entry, int value, String reason) {
        var rom = example();
        rom.putShort(rom.getInt(FG_TABLE + entry) + 4, (short) value);
        assertTrue(assertThrows(IOException.class, () -> read(rom)).getMessage().contains(reason));
    }

    @Test
    void capsTheLookupAtTheLastEntryAndKeepsItsUnsignedMagnitude() {
        var rom = RomByteReader.fromBytes(HexFormat.of().parseHex("ffff000a0002001080ff"));
        var table = LinkedCartridge.PullTable.read(rom, 2);
        assertEquals(0, table.at(9));
        assertEquals(8, table.at(10));
        assertEquals(136, table.at(11));
        assertEquals(1032, table.at(12));
        assertEquals(1032, table.at(200));
    }

    @Test
    void chaotixAddsAllSegmentsBeforeClampingDistanceAndReplacingTheMarker() throws IOException {
        var rom = RomByteReader.fromBytes(new byte[]{0, 4, 8, 12});
        var table = new LinkedCartridge.PullTable(10, rom);
        var link = new ChaotixInspector(table.start(), table.cap(), table::at);
        String observations = """
                segments distance marker region-A
                9 0 0 9 0
                5 0 5 10 1
                3 4 4 11 5
                13 0 0 13 65535
                8 0 7 13 65535
                """;
        assertEquals("Matched 5 link samples, 3 segmented, 2 capped",
                link.check(rom, lines(observations), "region-A").strip());
        assertThrows(IOException.class, () -> link.check(rom, lines(observations), "region-B"));
        IOException mismatch = assertThrows(IOException.class,
                () -> link.check(rom, lines(observations.replace("7 13", "7 15")), "region-A"));
        assertTrue(mismatch.getMessage().contains("sample 5"));
    }

    @Test
    void comparesSignedComponentsAndReadsTheExtendedCosineTail() {
        var table = ByteBuffer.allocate(320 * 2);
        for (int i = 0; i < 320; i++) {
            table.putShort((short) (TrigLookupTable.sinHex(i) << 6));
        }
        assertEquals(new CrackersInspector.Projection(0, 0),
                CrackersInspector.compare(RomByteReader.fromBytes(table.array())));
        // Change only X at angle 255. A wrapping cosine read would miss it.
        table.putShort(319 * 2, (short) (table.getShort(319 * 2) - 1));
        assertEquals(new CrackersInspector.Projection(1, 24),
                CrackersInspector.compare(RomByteReader.fromBytes(table.array())));
    }

    @Test
    void checksIndependentMovementCallsIncludingReverseAndBothPullGates() throws IOException {
        var sine = ByteBuffer.allocate(640);
        sine.putShort(64 * 2, (short) 0x4000).putShort(192 * 2, (short) -0x4000);
        var motion = new CrackersMotion(RomByteReader.fromBytes(sine.array()));
        // Reverse, cancellation, zero ground speed, then per-axis limiting.
        String input = """
                vx vy ground angle flags linkAngle pull dx dy
                1 1 1 0 8 64 -2 -255 -511
                -256 0 1 0 0 64 300 0 0
                3 5 0 0 0 64 20 3 5
                0 0 5000 0 0 64 -5000 1048576 -1048576
                """;
        assertEquals(new CrackersMotion.Comparison(4, 2), motion.compare(lines(input)));
        IOException mismatch = assertThrows(IOException.class,
                () -> motion.compare(lines(input.replace("-511", "-512"))));
        assertTrue(mismatch.getMessage().contains("call 1"));
        assertThrows(IOException.class, () -> motion.compare(lines(input.replace(" 64 ", " 256 "))));
        assertThrows(IOException.class, () -> motion.compare(lines(input.lines().findFirst().orElseThrow())));
    }

    private static BufferedReader lines(String text) {
        return new BufferedReader(new StringReader(text));
    }

    private static CrackersStage.Layers read(ByteBuffer rom) throws IOException {
        return CrackersStage.SPEED_SLIDER.read(RomByteReader.fromBytes(rom.array()));
    }

    private static final int FG_TABLE = 0x9C3A;

    // Synthetic Speed Slider directory. Each plane has one constant-colour pattern,
    // one chunk, two blocks and a single layout word. No cartridge bytes required.
    static ByteBuffer example() {
        var rom = ByteBuffer.allocate(0x11000).position(0x10000);
        putLayer(rom, 0x9C20, FG_TABLE, 0x40, 0x4C00);
        int collision = rom.position();
        rom.putInt(FG_TABLE + 12, collision);
        rom.put(collision, (byte) 0x91).put(collision + 0x400, (byte) 0x21);
        rom.position(collision + 0x800);
        putLayer(rom, 0x9C24, 0x9C5C, 0x41, 0);
        rom.putInt(0x9CA8, rom.position());
        return rom;
    }

    private static void putLayer(ByteBuffer rom, int art, int table, int base, int flags) {
        var hex = HexFormat.of();
        rom.putShort(table - 14, (short) 0x0202).putShort(table - 10, (short) base);
        // Eight two-bit Nemesis codes fill both bytes exactly. The final peek needs
        // one more byte, as it does in the Techno Tower background.
        rom.putInt(art, rom.position()).put(hex.parseHex("0001827200ff0000"));
        // Enigma common-word runs of 4, 128 and 1 followed by the end marker.
        rom.putInt(table, rom.position()).put(hex.parseHex("0100000020004ff8"));
        rom.putInt(table + 4, rom.position()).putInt(0x01000000).putShort((short) flags)
                .put(hex.parseHex("7df7df7df7dffe00"));
        rom.putInt(table + 8, rom.position()).put(hex.parseHex("01000000010043f8"));
    }
}
