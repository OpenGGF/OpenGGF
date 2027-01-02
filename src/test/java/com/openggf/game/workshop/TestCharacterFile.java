package com.openggf.game.workshop;

import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.platform.StorageLocations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TestCharacterFile {
    private static final String HASH = "0123456789abcdef".repeat(4);
    private static final String SKY = """
            {"v":1,"name":"Sky","moves":"tails.v1","rig":"s2.duo.v1","fit":"classic",
            "packs":[{"id":"skyloom-scarves","version":"1.2.0","sha256":"%s"}],
            "parts":{"head":["s2.rev01","tails"],"body":["s2.rev01","tails"],"shoes":["s2.rev01","sonic"],
            "neck":["skyloom-scarves","short"]},
            "colors":[511,318,181,100,19,1,438,292,146,73,448,464,480,495,504],
            "inks":[["shoes",12,3],["neck",4,8]]}
            """.formatted(HASH).replace("\n", "");

    private static CharacterRecipe parse(String json) throws IOException {
        return CharacterFile.decode(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test void portableExampleIsCanonicalImmutableAndKeepsUnavailableParts() throws IOException {
        var design = parse(SKY);
        assertEquals(Moves.TAILS, design.moves());
        assertTrue(design.hasUnavailableParts());
        assertNull(WorkshopLaunch.seat(design).look());
        var untrusted = new com.openggf.game.coop.CoopSession.Seat("tails",
                new String(CharacterFile.encodeLook(design), StandardCharsets.UTF_8));
        assertTrue(WorkshopLaunch.read(untrusted).isEmpty());
        assertEquals(436, SKY.length());
        assertArrayEquals(SKY.getBytes(StandardCharsets.UTF_8), CharacterFile.encode(design));
        assertThrows(UnsupportedOperationException.class, () -> design.inks().clear());
        assertThrows(UnsupportedOperationException.class, () -> design.parts().clear());
        assertThrows(UnsupportedOperationException.class, () -> design.colors().clear());
        assertThrows(UnsupportedOperationException.class, () -> design.packs().clear());
        var edited = design.painted(1, 0).renamed("金色").movingLike(Moves.SONIC);
        assertEquals(511, design.colors().getFirst());
        assertEquals(design.packs(), edited.packs());
        assertEquals(design.parts(), edited.parts());
        assertEquals(edited, CharacterFile.decode(CharacterFile.encode(edited)));
        var plain = CharacterRecipe.create("安".repeat(24), Moves.SONIC).painted(15, 0);
        assertFalse(plain.hasUnavailableParts());
        assertEquals(plain, CharacterFile.decode(CharacterFile.encode(plain)));
        assertNotEquals(plain.colors().getFirst(), plain.colors().getLast());
    }

    @Test void refusesUnknownFieldsTypesAndOutOfDomainValuesBeforePublication() {
        List<String> bad = List.of(
                SKY + "{}", "[%s]".formatted(SKY), "null", "",
                SKY.replace("\"v\":1", "\"v\":2"), SKY.replace("\"v\":1", "\"v\":1.0"),
                SKY.replace("\"v\":1", "\"v\":1,\"v\":1"), SKY.replace("\"v\":1", "\"v\":1,\"badges\":[]"),
                SKY.replace("\"fit\"", "\"speed\""), SKY.replace("classic", "giant"),
                SKY.replace("s2.duo.v1", "s2.duo.v9"), SKY.replace("tails.v1", "mod:factory"),
                SKY.replace("1.2.0", "1.02.0"), SKY.replace("1.2.0", "65536.2.0"),
                SKY.replace("1.2.0", "1.2"), SKY.replace("1.2.0", "1.2.0-alpha"),
                SKY.replace("Sky", "  "), SKY.replace("Sky", "a".repeat(25)),
                SKY.replace("Sky", "e\\u0301"), SKY.replace("Sky", "a\\u202Eb"),
                SKY.replace("Sky", "a\\nB"), SKY.replace("Sky", "\\udfff"),
                SKY.replace("Sky", "😀".repeat(19)), SKY.replace("Sky", "x".repeat(100)),
                SKY.replace("511,", ""), SKY.replace("511", "512"), SKY.replace("511", "-1"),
                SKY.replace("511", "\"511\""), SKY.replace("511", "null"), SKY.replace("511", "1e2"),
                SKY.replace("511", "4294967296"), SKY.replace("511", "[".repeat(20) + "1" + "]".repeat(20)),
                SKY.replace("511", "[" + "1,".repeat(514) + "1]"),
                SKY.replace("[\"neck\",4,8]", "[\"shoes\",12,2]"),
                SKY.replace("12,3", "0,3"), SKY.replace("12,3", "12,16"),
                SKY.replace("1.2.0", "01.2.0"), SKY.replace("1.2.0", "1.65536.0"),
                SKY.replace("skyloom-scarves", "../escape"), SKY.replace(HASH, HASH.toUpperCase()),
                SKY.replace(HASH, HASH.substring(1)), SKY.replace("skyloom-scarves\",\"short", "builtin\",\"none"),
                SKY.replace("short", "../../part"), SKY.replace("short", "x".repeat(33)),
                SKY.replace("s2.rev01", "missing"), SKY.replace("\"body\"", "\"shoes\""),
                SKY.replace("\"name\":\"Sky\"", "\"name\":null"),
                SKY.replace("\"id\":", "\"url\":\"file:///x\",\"id\":"),
                SKY.replace("\"colors\":[", "\"colors\":[" + "0,".repeat(2350)));
        for (var value : bad) assertThrows(IOException.class, () -> parse(value), value);
    }

    @Test void fullInkTableAndTwoReferencedPinsFitAndRemainCanonical() throws IOException {
        String pin = "{\"id\":\"skyloom-scarves\",\"version\":\"1.2.0\",\"sha256\":\"" + HASH + "\"}";
        String second = pin.replace("skyloom-scarves", "boots");
        String both = SKY.replace(pin, pin + "," + second)
                .replace("\"shoes\":[\"s2.rev01\",\"sonic\"]", "\"shoes\":[\"boots\",\"pair\"]");
        var inks = new java.util.StringJoiner(",");
        for (var slot : CharacterRecipe.Slot.values()) {
            for (int i = 1; i <= 15; i++) inks.add("[\"" + slot.id + "\"," + i + ",15]");
        }
        String full = both.replace("[\"shoes\",12,3],[\"neck\",4,8]", inks.toString());
        var design = parse(full);
        assertEquals(60, design.inks().size());
        assertEquals(2, design.packs().size());
        assertEquals("boots", design.packs().getFirst().id());
        byte[] canonical = CharacterFile.encode(design);
        assertTrue(canonical.length <= 3072);
        assertArrayEquals(canonical, CharacterFile.encode(CharacterFile.decode(canonical)));
        assertThrows(IOException.class, () -> parse(both.replace(second, pin)));
        assertThrows(IOException.class, () -> parse(both.replace(second, second + "," + pin)));
        assertThrows(IOException.class, () -> parse(full.replace("[\"head\",1,15]",
                "[\"head\",1,15],[\"head\",1,15]")));
        assertThrows(IOException.class, () -> parse(SKY.replace("skyloom-scarves", "builtin")));
        assertThrows(IOException.class, () -> parse(SKY.replace("skyloom-scarves", "openggf")));
    }

    @Test void lifeCounterKeepsTheStockLabelUnlessTheWholeNameFits() {
        var tiles = new com.openggf.level.Pattern[12];
        java.util.Arrays.setAll(tiles, i -> new com.openggf.level.Pattern());
        var stock = com.openggf.game.sonic2.Sonic2HudStaticArtFactory.create(null, tiles, false);
        assertSame(stock, WorkshopLife.named(stock, "Longer"));
        assertSame(stock, WorkshopLife.named(stock, "春"));
        var named = WorkshopLife.named(stock, "Sky");
        assertSame(stock.livesFrame(), named.livesFrame());
        for (int i = 0; i < 12; i++) {
            if (i < 4 || i % 2 == 1) assertSame(tiles[i], named.patterns()[i]);
        }
        assertEquals(12, named.patterns()[4].getPixel(1, 0));
        assertEquals(0, stock.patterns()[4].getPixel(1, 0));
    }

    @Test void choosingAReplacementOnlyRetiresTheOldSlotsReferences() throws IOException {
        var sky = parse(SKY);
        var shoes = sky.wearing(CharacterRecipe.Slot.SHOES, "comet");
        assertEquals(sky.packs(), shoes.packs());
        assertEquals(1, shoes.inks().size());
        var ready = shoes.wearing(CharacterRecipe.Slot.NECK, null);
        assertFalse(ready.hasUnavailableParts());
        assertEquals(ready, CharacterFile.decode(CharacterFile.encode(ready)));
        assertEquals("comet", ready.movingLike(Moves.SONIC).equipped(CharacterRecipe.Slot.SHOES));
        assertThrows(IllegalArgumentException.class, () -> ready.wearing(CharacterRecipe.Slot.SHOES, "script"));
    }

    @Test void strictUtf8AndExactFileBoundary() throws IOException {
        assertEquals(parse(SKY), parse(SKY + " ".repeat(CharacterFile.MAX_BYTES - SKY.length())));
        assertThrows(IOException.class, () -> parse(SKY + " ".repeat(CharacterFile.MAX_BYTES + 1 - SKY.length())));
        byte[] corrupted = SKY.getBytes(StandardCharsets.UTF_8);
        corrupted[SKY.indexOf("Sky")] = (byte) 0xc0;
        assertThrows(IOException.class, () -> CharacterFile.decode(corrupted));
        assertThrows(IOException.class, () -> CharacterFile.decode(SKY.getBytes(StandardCharsets.UTF_16LE)));
    }

    @Test void importingAndEditingNeverOverwriteOriginalOrAnotherExport(@TempDir Path home) throws IOException {
        Path source = Files.writeString(home.resolve("friend.ogfoc"), SKY);
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        assertTrue(library.list().entries().isEmpty());
        var one = library.importFile(source);
        var two = library.importFile(source);
        assertNotEquals(one.id(), two.id());
        var renamed = library.rename(one, "Summer");
        var copy = library.copy(renamed, "Other");
        var edited = library.save(copy, copy.design().painted(1, 0));
        assertThrows(IOException.class, () -> library.save(one, two.design()));
        assertThrows(IOException.class, () -> library.delete(copy));
        Path out = library.exportFile(renamed.design(), home);
        Path next = library.exportFile(edited.design(), home);
        assertNotEquals(out, next);
        assertEquals(renamed.design(), CharacterFile.read(out));
        assertEquals(edited.design(), CharacterFile.read(next));
        assertEquals(SKY, Files.readString(source));
        Files.delete(source);
        library.delete(renamed);
        var reopened = new CharacterLibrary(StorageLocations.rootedAt(home));
        assertEquals(List.of(edited, two), reopened.list().entries());
        Path broken = Files.writeString(StorageLocations.rootedAt(home).machineState().resolve("characters").resolve(UUID.randomUUID() + ".ogfoc"), "{}");
        assertEquals(1, reopened.list().unreadable());
        assertThrows(IOException.class, () -> reopened.importFile(broken));
        assertEquals(List.of(edited, two), reopened.list().entries());
        assertFalse(Files.exists(home.resolve("mods")));
        assertFalse(Files.exists(home.resolve("saves")));
    }

    @Test void refusalLeavesTheLibraryAndForeignFilesAlone(@TempDir Path home) throws IOException {
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        Path foreign = Files.writeString(home.resolve("other.json"), SKY);
        assertThrows(IOException.class, () -> library.importFile(foreign));
        assertThrows(IOException.class, () -> library.importFile(home));
        Path tooBig = Files.writeString(home.resolve("large.ogfoc"), " ".repeat(4097));
        assertThrows(IOException.class, () -> library.importFile(tooBig));
        assertFalse(Files.exists(StorageLocations.rootedAt(home).machineState().resolve("characters")));
        assertThrows(IOException.class, () -> library.exportFile(parse(SKY), foreign));
        assertEquals(SKY, Files.readString(foreign));
    }
}
