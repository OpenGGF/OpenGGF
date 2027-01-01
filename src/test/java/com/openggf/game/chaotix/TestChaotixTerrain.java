package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.game.chaotix.ChaotixTether.Corner;
import com.openggf.game.chaotix.ChaotixTether.Lengths;
import com.openggf.game.chaotix.ChaotixTether.Player;
import com.openggf.game.chaotix.ChaotixTether.Point;
import com.openggf.game.chaotix.ChaotixTether.Route;
import com.openggf.game.chaotix.ChaotixTether.State;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class TestChaotixTerrain {
    private static final ChaotixMap.Stage STAGE = new ChaotixMap.Stage(1, 2, 4);
    private static final int BLOCKS = 0x211000;
    private static final int LAYOUT = 0x212000;

    @Test
    void followsRelativeTablesSharedGroupsAndTheCorrectShapeBank() throws IOException {
        var rom = cartridge();
        var map = ChaotixMap.read(RomByteReader.fromBytes(rom.array()), STAGE);
        assertFalse(map.catches(0, 0, false), "primary shape is excluded");
        assertTrue(map.catches(255, 127, true));
        assertTrue(map.catches(-1, -1, true), "masked negative coordinates");
        rom.putShort(BLOCKS + 4, (short) 0xE003);
        assertFalse(ChaotixMap.read(RomByteReader.fromBytes(rom.array()), STAGE).catches(16, 48, true),
                "one solidity bit cannot catch the band");
        rom.putShort(LAYOUT + 4, (short) 1);
        assertThrows(IOException.class, () -> ChaotixMap.read(RomByteReader.fromBytes(rom.array()), STAGE),
                "the second cell references an absent block");
    }

    @Test
    void growsBothLegsAroundAnObstacleThenReleasesTheBand() {
        var sampler = RomByteReader.fromBytes(new byte[] {0, 1, 2, 2, 3, 3, 3});
        var tether = new ChaotixTether((x, y, alternate) ->
                !alternate && x >= 48 && x < 80 && y < 16 && y >= (x < 64 ? 0 : -16), sampler);
        Player a = new Player(new Point(16, 8), false);
        Player b = new Player(new Point(112, 8), false);
        var first = new Corner(new Point(48, 15), 1);
        var second = new Corner(new Point(79, 15), 1);
        var bent = tether.step(State.INITIAL, a, b, 2, true, true);
        assertEquals(new Route(first, null), bent.route());
        var twice = tether.step(bent, a, b, 2, true, true);
        assertEquals(new Route(first, second), twice.route());
        assertEquals(new Lengths(32, 31, 33), twice.lengths());
        assertEquals(twice, tether.step(twice, a, b, 2, true, true));
        var recalled = tether.step(twice, a, b, 0x1A, true, true);
        assertEquals(twice.lengths(), recalled.lengths());
        assertEquals(new Route(null, second), recalled.route());
        var crossed = tether.step(twice, a, new Player(b.centre(), true), 2, true, true);
        assertEquals(recalled.route(), crossed.route());
        assertEquals(new Lengths(96, 0, 0), crossed.lengths());
        var clear = tether.step(bent, new Player(new Point(16, 17), false),
                new Player(new Point(112, 17), false), 2, true, true);
        assertEquals(Route.STRAIGHT, clear.route());
    }

    @Test
    void signedThresholdIncludesBothLimitsAndEachLegHasItsOwnCap() {
        var tether = new ChaotixTether((x, y, path) -> false,
                RomByteReader.fromBytes(new byte[] {0, 1, 2, 2, 3, 3, 3}));
        var a = new Point(10, 30);
        for (int sign : new int[] {-1, 1}) {
            var bent = new Route(new Corner(new Point(50, 30 + sign), sign), null);
            assertEquals(bent, tether.update(bent, a, false, new Point(106, 30), false));
            assertEquals(Route.STRAIGHT, tether.update(bent, a, false, new Point(105, 30), false));
        }
        var corner = new Corner(new Point(40, 70), 1);
        assertEquals(new Lengths(50, 0, 256),
                Lengths.along(new Route(corner, null), a, new Point(40, 370)));
    }

    @Test
    void controlledPartnerDefersThePullAndRecalledPartnerKeepsTheLastMeasurement() throws IOException {
        var rom = RomByteReader.fromBytes(cartridge().array());
        var pair = new ChaotixPair(ChaotixMap.read(rom, STAGE), rom,
                new ChaotixLink(100, 175, distance -> (1 + distance - 100) * 8));
        var cpu = new ChaotixPair.Controls(5, true, 0, true);
        var a = new ChaotixPair.Body(new Point(102, 112), 1, 2, 0, 0, 24, 1);
        var b = new ChaotixPair.Body(new Point(212, 112), 1, 2, 0, 0, 0, 1);
        var stretched = pair.step(a, b, cpu);
        assertEquals(new ChaotixPair.Angles(0, 128), stretched.angles());
        assertEquals(88, stretched.firstPull());
        assertEquals(88, stretched.secondPull());
        var free = pair.step(a, b, new ChaotixPair.Controls(5, true, 0, false));
        assertEquals(88, free.firstPull());
        assertEquals(0, free.secondPull());
        var recall = pair.step(new ChaotixPair.Body(a.centre(), 1, 2, 0, 0, 1, 175),
                new ChaotixPair.Body(new Point(106, 112), 0, 0x1A, 0, 0, 0, 1), cpu);
        assertEquals(stretched.link(), recall.link());
        assertEquals(0, recall.firstPull());
        assertEquals(0, recall.secondPull());
        assertEquals(-86, recall.focus().y());
    }

    @Test
    void validatesEveryPollIncludingWrapAndDoesNotImportAnObservedCorner() throws IOException {
        var rom = RomByteReader.fromBytes(cartridge().array());
        var link = new ChaotixLink(100, 175, ignored -> 8);
        String samples = """
                stage 1 2 4 %s
                90 65535 156 112 0 166 112 0 2 5 255 0 0 0 8 0 0 0 254 8 1 0 1 0 0 0 0 0 0 10 0 0 10 0 0 0 0 128 0 0
                91 0 157 112 0 166 112 2 2 5 255 0 0 0 8 0 0 0 254 8 2 0 2 0 0 0 0 0 0 9 0 0 9 0 0 0 0 128 0 0
                end 2
                """.formatted(ChaotixMap.read(rom, STAGE).fingerprint());
        assertTrue(compare(rom, link, samples).contains("2 tether updates"));
        assertThrows(IOException.class, () -> compare(rom, link, samples.replace("91 0", "91 1")));
        assertThrows(IOException.class, () -> compare(rom, link, samples.replace("1 0 0 0 0 0 0 10", "1 44 34 1 0 0 0 10")));
        assertThrows(IOException.class, () -> compare(rom, link, samples.replace("end 2", "")));
    }

    private static String compare(RomByteReader rom, ChaotixLink link, String rows) throws IOException {
        return new ChaotixContacts(rom, link).compare(new BufferedReader(new StringReader(rows)));
    }

    // The foreground and background share definitions and blocks here. The
    // Enigma payloads are a repeated descriptor (64 words) and two layout cells.
    private static ByteBuffer cartridge() {
        return cartridge(STAGE);
    }

    static ByteBuffer cartridge(ChaotixMap.Stage stage) {
        int slot = stage.offset();
        ByteBuffer rom = ByteBuffer.allocate(0x2B5200);
        int table = 0x22E974 + slot + 0x400;
        rom.putShort(0x22E974 + slot, (short) 0x400);
        rom.putInt(table, 0x03910000).putInt(table + 4, 0x03911000).putInt(table + 8, 0x01912000);
        rom.putShort(0x22F1AC + slot, (short) -0x400).putInt(0x22F1AC + slot - 0x400, 0x930000);
        rom.putShort(0x2B4B74 + slot, (short) 0x300).putInt(0x2B4B74 + slot + 0x300, 0x940000);
        rom.putShort(0x240002, (short) 8).putShort(0x240004, (short) 0x0201);
        rom.put(0x230003, (byte) 2).put(0x230403, (byte) 4).put(0x228B8E, (byte) 4);
        rom.position(BLOCKS).put(HexFormat.of().parseHex("01000000F0037DF7DFFE00"));
        rom.position(LAYOUT).put(HexFormat.of().parseHex("01000000000043F8"));
        return rom;
    }
}
