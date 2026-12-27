package com.openggf.tools.modsdk;

import com.openggf.level.Pattern;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.modsdk.AirSprites.Picture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Fits made-up art to the real game's frames and palettes. The stock frames only ever come from the ROM. */
@RequiresRom(SonicGame.SONIC_3K)
class TestAirImportArt {
    @TempDir Path temp;
    private Path mod, out, rom;

    @BeforeEach
    void folders() throws IOException {
        mod = Files.createDirectories(temp.resolve("skin/sprites")).getParent();
        Files.writeString(mod.resolve("mod.json"), "{\"Metadata\":{\"Name\":\"Skin\",\"Author\":\"A\",\"Description\":\"B\"}}");
        out = temp.resolve("project");
        rom = RomTestUtils.ensureSonic3kRomAvailable().toPath();
    }

    @Test
    void redrawnPosesKeepTheirPixelsAndSlopesFollowTheFlatFrame() throws Exception {
        var donor = PlayableSkinTool.requireDonorProvider(com.openggf.game.GameModuleRegistry.createStockModule(
                com.openggf.game.GameId.fromCode("s3k")), "s3k");
        var stock = PlayableSkinTool.loadSource(rom, "s3k", "sonic", donor);
        int[] line = AirColours.of(stock.palette());

        // An L shape, 20 wide and 30 high, in palette colour 2 with one pixel of colour 9.
        int[] pixels = new int[20 * 30];
        for (int y = 0; y < 30; y++) for (int x = 0; x < 20; x++) pixels[y * 20 + x] = y > 22 || x < 7 ? 2 : 16;
        pixels[3 * 20 + 2] = 9;
        Files.write(mod.resolve("sprites/l.bmp"), TestAirImport.bmp(20, 30, pixels));
        // Frame 0x90 as a mod would copy it from the game, once by palette number and once in colour.
        Picture original = AirPoses.draw(stock.art(), 0x90);
        int[] copy = original.pixels().clone();
        for (int i = 0; i < copy.length; i++) if (copy[i] == 0) copy[i] = 16;
        Files.write(mod.resolve("sprites/copy.bmp"), TestAirImport.bmp(original.width(), original.height(), copy));
        Files.write(mod.resolve("sprites/copy.png"), PngCodec.encode(coloured(original, line)));
        String at = "\"Center\":\"" + -original.x() + "," + -original.y() + "\"";
        Files.writeString(mod.resolve("sprites/sonic.json"), """
                {"character_sonic_0x01":{"File":"l.bmp","Center":"10,15"},
                 "character_sonic_0x90":{"File":"copy.bmp",%s},
                 "character_sonic_0xba":{"File":"l.bmp","Center":"9,9"}}""".formatted(at));

        String console = importAir();
        assertTrue(console.contains("Carried over: 5 Sonic poses."), console);
        assertTrue(console.contains("Left out: 1 untouched Sonic pose."), console);
        assertEquals(Set.of("sonic-1.ggfs", "sonic-9.ggfs", "sonic-17.ggfs", "sonic-25.ggfs", "sonic-186.ggfs"), art());
        Picture pose = drawn("sonic-1.ggfs", 0);
        assertEquals(List.of(-10, -15, 20, 30), List.of(pose.x(), pose.y(), pose.width(), pose.height()));
        for (int i = 0; i < pixels.length; i++) assertEquals(pixels[i] == 16 ? 0 : pixels[i], pose.pixels()[i], "pixel " + i);
        // Two steps of 45 degrees turn it on its side.
        Picture turned = drawn("sonic-17.ggfs", 0);
        assertEquals(List.of(30, 20), List.of(turned.width(), turned.height()));
        assertPackages();
    }

    @Test
    void aFullMonitorSetBecomesOneSheetWithTheIconFirst() throws Exception {
        List<String> icons = List.of("static", "sonic", "robotnik", "ring", "speedshoes", "fireshield", "lightningshield",
                "bubbleshield", "invincibility", "super");
        Files.write(mod.resolve("sprites/case.png"), TestAirImport.png(40, 32, 0xFF909090));
        Files.write(mod.resolve("sprites/broken.png"), TestAirImport.png(40, 14, 0xFF909090));
        Files.write(mod.resolve("sprites/icon.png"), TestAirImport.png(16, 14, 0xFFE02020));
        String sprites = icons.stream().map(icon -> "\"monitor_icon_" + icon + "\":{\"File\":\"icon.png\",\"Center\":\"8,7\"}")
                .collect(Collectors.joining(",\n"));
        Files.writeString(mod.resolve("sprites/monitors.json"), "{\"monitor_s3_intact\":{\"File\":\"case.png\",\"Center\":\"20,16\"},\n"
                + "\"monitor_s3_broken\":{\"File\":\"broken.png\",\"Center\":\"20,-2\"},\n" + sprites + "}");

        String console = importAir();
        assertTrue(console.contains("Carried over: 12 monitor frames."), console);
        var sheet = BakedSheetReader.read(Files.readAllBytes(resources().resolve("art/monitor.ggfs")));
        assertEquals(12, sheet.frames().size());
        List<SpriteMappingPiece> body = sheet.frames().getFirst().mapping().pieces();
        assertEquals(2, body.size());
        for (int frame = 1; frame <= icons.size(); frame++) {
            List<SpriteMappingPiece> pieces = sheet.frames().get(frame).mapping().pieces();
            assertEquals(body, pieces.subList(1, pieces.size()));
            SpriteMappingPiece icon = pieces.getFirst();
            assertEquals(List.of(-8, -12, 2, 2), List.of(icon.xOffset(), icon.yOffset(), icon.widthTiles(), icon.heightTiles()));
        }
        assertEquals(2, drawn("monitor.ggfs", 11).y());
        assertPackages();
    }

    /** A BMP sheet holds the game's palette numbers, not colours. */
    @Test
    void aMonitorSetDrawnInPaletteNumbersKeepsThem() throws Exception {
        int[] second;
        try (var game = new com.openggf.data.Rom()) {
            assertTrue(game.open(rom.toString()));
            second = AirMonitor.sharedSecondLine(com.openggf.data.RomByteReader.fromRom(game));
        }
        // Icons may use the second line. Take two of its colours that every level shares.
        int[] shared = java.util.stream.IntStream.range(1, 16).filter(i -> second[i] >= 0
                && java.util.stream.IntStream.range(1, i).noneMatch(j -> second[j] == second[i])).toArray();
        int a = shared[0], b = shared[shared.length - 1];
        int[] icon = new int[16 * 16], body = new int[32 * 32];
        for (int i = 0; i < icon.length; i++) icon[i] = 16 + (i % 16 < 8 ? a : b);
        for (int i = 0; i < body.length; i++) body[i] = i % 32 < 16 ? 2 : 9;
        Files.write(mod.resolve("sprites/icon.bmp"), TestAirImport.bmp(16, 16, icon));
        Files.write(mod.resolve("sprites/case.bmp"), TestAirImport.bmp(32, 32, body));
        Files.write(mod.resolve("sprites/blank.bmp"), TestAirImport.bmp(16, 16, new int[256]));
        // Another sheet's palette starts at the end of the file, which only matters to a program that reads it.
        byte[] cut = TestAirImport.bmp(8, 8, java.util.stream.IntStream.generate(() -> 200).limit(64).toArray());
        java.nio.ByteBuffer.wrap(cut).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(14, cut.length);
        Files.write(mod.resolve("sprites/cut.bmp"), cut);
        Files.writeString(mod.resolve("sprites/other.json"), "{\"hud_cut\":{\"File\":\"cut.bmp\"}}");
        Files.writeString(mod.resolve("sprites/monitors.json"), "{" + Stream.of("s3_intact", "s3_broken", "icon_static", "icon_sonic",
                "icon_robotnik", "icon_ring", "icon_speedshoes", "icon_fireshield", "icon_lightningshield", "icon_bubbleshield",
                "icon_invincibility", "icon_super").map(name -> "\"monitor_" + name + "\":{\"File\":\"" + (name.equals("icon_super")
                ? "blank.bmp" : name.startsWith("icon") ? "icon.bmp" : "case.bmp") + "\"}").collect(Collectors.joining(",\n")) + "}");

        assertTrue(importAir().contains("Carried over: 12 monitor frames."));
        Picture intact = drawn("monitor.ggfs", 0);
        for (int i = 0; i < body.length; i++) assertEquals(body[i], intact.pixels()[i], "case pixel " + i);
        var sheet = BakedSheetReader.read(Files.readAllBytes(resources().resolve("art/monitor.ggfs")));
        SpriteMappingPiece piece = sheet.frames().get(1).mapping().pieces().getFirst();
        assertEquals(1, piece.paletteIndex());
        assertEquals(List.of(a, b), List.of((int) sheet.patterns()[piece.tileIndex()].getPixel(0, 0),
                (int) sheet.patterns()[piece.tileIndex() + 2].getPixel(0, 0)));
        // The icon that rises from a broken monitor is the first piece, even when it is blank.
        List<SpriteMappingPiece> blank = sheet.frames().get(10).mapping().pieces();
        assertEquals(sheet.frames().getFirst().mapping().pieces(), blank.subList(1, blank.size()));
        assertPackages();
    }

    @Test
    void aRecolourOfUntouchedFramesIsReported() throws Exception {
        var donor = PlayableSkinTool.requireDonorProvider(com.openggf.game.GameModuleRegistry.createStockModule(
                com.openggf.game.GameId.fromCode("s3k")), "s3k");
        Picture original = AirPoses.draw(PlayableSkinTool.loadSource(rom, "s3k", "sonic", donor).art(), 0x94);
        Files.write(mod.resolve("sprites/copy.bmp"), TestAirImport.bmp(original.width(), original.height(), original.pixels()));
        Files.write(mod.resolve("sprites/pose.bmp"), TestAirImport.bmp(8, 8, java.util.stream.IntStream.generate(() -> 2).limit(64).toArray()));
        Files.writeString(mod.resolve("sprites/poses.json"), """
                {"character_sonic_0x94":{"File":"copy.bmp","Center":"%d,%d"},
                 "character_tails_0x90":{"File":"pose.bmp","Center":"4,4"}}""".formatted(-original.x(), -original.y()));
        Files.createDirectories(mod.resolve("palettes"));
        Files.write(mod.resolve("palettes/character_palette_sonic.png"), TestAirImport.png(32, 1, 0xFF20E020));

        String console = importAir();
        assertTrue(console.contains("Carried over: 1 Tails pose."), console);
        assertTrue(console.contains("Missing: 1 palette."), console);
    }

    @Test
    void theReportNamesSlopeDrawingsAndColoursThatDoNotComeAcross() throws Exception {
        // A square looks the same after a quarter turn, so frame 17 passes as finished. The other two are absent.
        int[] square = new int[30 * 30];
        java.util.Arrays.fill(square, 2);
        Files.write(mod.resolve("sprites/square.bmp"), TestAirImport.bmp(30, 30, square));
        Files.writeString(mod.resolve("sprites/sonic.json"), """
                {"character_sonic_0x01":{"File":"square.bmp","Center":"15,15"},
                 "character_sonic_0x11":{"File":"square.bmp","Center":"15,15"},
                 "character_tails_0xff":{"File":"square.bmp","Center":"15,15"}}""");
        Files.createDirectories(mod.resolve("palettes"));
        Files.write(mod.resolve("palettes/character_palette_sonic.png"), TestAirImport.png(32, 1, 0xFF20E020));

        String console = importAir(), notes = Files.readString(out.resolve("IMPORT.md"));
        assertTrue(console.contains("Missing: 1 Sonic slope drawing, 1 palette."), console);
        assertTrue(notes.contains("frames 17. At least half of the slope frames are unfinished"), notes);
        assertTrue(notes.contains(" Sonic frames keep the game's own colours"), notes);
        assertTrue(notes.contains("1 extra Tails pose"), notes);
    }

    @Test
    void aPaletteOfAnImpossibleSizeIsReported() throws Exception {
        Files.write(mod.resolve("sprites/pose.bmp"), TestAirImport.bmp(8, 8, java.util.stream.IntStream.generate(() -> 2).limit(64).toArray()));
        Files.writeString(mod.resolve("sprites/poses.json"), "{\"character_sonic_0x90\":{\"File\":\"pose.bmp\",\"Center\":\"4,4\"}}");
        byte[] palette = TestAirImport.png(32, 1, 0xFF20E020);
        java.nio.ByteBuffer.wrap(palette).putInt(16, 10_000).putInt(20, 10_000);
        Files.createDirectories(mod.resolve("palettes"));
        Files.write(mod.resolve("palettes/character_palette_sonic.png"), palette);

        String console = importAir();
        assertTrue(console.contains("Missing: 1 palette."), console);
        assertTrue(Files.readString(out.resolve("IMPORT.md")).contains("the image is 10000x10000, which is too large"));
    }

    private static PixelImage coloured(Picture picture, int[] line) {
        int[] argb = new int[picture.pixels().length];
        for (int i = 0; i < argb.length; i++) argb[i] = picture.pixels()[i] == 0 ? 0 : 0xFF000000 | line[picture.pixels()[i]];
        return new PixelImage(picture.width(), picture.height(), argb);
    }

    /** Puts a written frame back together, with the first piece in front. */
    private Picture drawn(String file, int frame) throws IOException {
        var sheet = BakedSheetReader.read(Files.readAllBytes(resources().resolve("art").resolve(file)));
        Pattern[] tiles = sheet.patterns();
        int[] canvas = new int[256 * 256];
        for (SpriteMappingPiece piece : sheet.frames().get(frame).mapping().pieces().reversed()) {
            for (int x = 0; x < piece.widthTiles() * 8; x++) for (int y = 0; y < piece.heightTiles() * 8; y++) {
                int pixel = tiles[piece.tileIndex() + x / 8 * piece.heightTiles() + y / 8].getPixel(x % 8, y % 8);
                if (pixel != 0) canvas[(128 + piece.yOffset() + y) * 256 + 128 + piece.xOffset() + x] = pixel;
            }
        }
        return Picture.crop(canvas, 256, 256, -128, -128);
    }

    private String importAir() {
        return TestAirImport.run(0, "import-air", mod.toString(), "--out", out.toString(), "--rom", rom.toString());
    }

    private void assertPackages() {
        TestAirImport.run(0, "package", "--input", resources().toString(), "--out", temp.resolve("mod.jar").toString(), "--warnings", "error");
    }

    private Path resources() { return out.resolve("src/main/resources"); }

    private Set<String> art() throws IOException {
        try (var files = Files.list(resources().resolve("art"))) {
            return files.map(file -> file.getFileName().toString()).collect(Collectors.toCollection(TreeSet::new));
        }
    }
}
