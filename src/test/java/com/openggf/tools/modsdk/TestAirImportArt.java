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
