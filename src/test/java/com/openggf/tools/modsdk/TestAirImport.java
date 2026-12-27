package com.openggf.tools.modsdk;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModManifestParser;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Drives {@code ggfmod import-air} with small made-up mods. No part of a real mod is used. */
class TestAirImport {
    private static final Path SILENCE = Path.of("src/test/resources/mods/audio-fixtures/generated-silence-8000-mono.ogg");
    @TempDir Path temp;
    private Path mod, out;

    @BeforeEach
    void folders() throws IOException {
        mod = Files.createDirectory(temp.resolve("Neon Nights"));
        out = temp.resolve("project");
    }

    @Test
    void musicBecomesAPackThatPackagesWithoutWarnings() throws Exception {
        write("mod.json", """
                {
                  // A.I.R. accepts comments and trailing commas
                  "Metadata": { "Name": "Neon \\"Nights\\" 🎵", "Author": "Ana\\nB", "ModVersion": "v2.1", "Description": "New: music", },
                }""");
        copyOgg("audio/One.OGG");
        copyOgg("audio/fast.ogg");
        write("audio/audio_replacements.json", """
                {
                  "01": { "File": "one.ogg", "Type": "Music", "LoopStart": "100", "Volume": "0.5" },
                  "01_fast": { "File": "fast.ogg", "Type": "Music" },
                  "02": { "File": "gone.ogg", "Type": "Music" },
                  "18": { "File": "one.ogg", "Type": "Jingle" },
                  "33": { "File": "one.ogg", "Type": "Sound" },
                  "dc": { "File": "one.ogg", "Type": "Music", "LoopStart": "99999999" },
                  "my_song": { "File": "one.ogg", "Type": "Music" }
                }""");
        String console = importAir(0, "--id", "neon");

        assertTrue(console.contains("Imported part of \"Neon \"Nights\" 🎵\" into"), console);
        assertTrue(console.contains("Carried over: 3 music tracks."), console);
        assertTrue(console.contains("Missing: 1 music track, 1 sound effect."), console);
        assertTrue(console.contains("Left out: 1 fast track, 1 A.I.R.-only sound."), console);
        ModManifest manifest = manifest();
        assertEquals("neon", manifest.id());
        assertEquals("Neon \"Nights\" 🎵", manifest.name());
        assertEquals(List.of("Ana B"), manifest.authors());
        assertEquals("2.1.0", manifest.version().toString());
        // 0x33 is the ring sound in A.I.R. and the credits music in OpenGGF, where DC belongs.
        assertEquals(Map.of(0x01, "air-01", 0x18, "air-18", 0x2E, "air-18", 0x33, "air-dc"), manifest.audioOverrides());
        String audio = Files.readString(resources().resolve("audio/audio-manifest.yaml"));
        assertTrue(audio.contains("""
                  - id: air-01
                    assetPath: audio/air-01.ogg
                    loop: true
                    loopStartFrame: 100
                    gain: 0.5
                    tempoEffects: true
                """), audio);
        assertTrue(audio.contains("""
                  - id: air-18
                    assetPath: audio/air-01.ogg
                    loop: false
                """), audio);
        String notes = notes();
        assertTrue(notes.contains("`one.ogg` starts its loop after its own end"), notes);
        assertTrue(notes.contains("`gone.ogg` is not in the mod"), notes);
        assertFalse(notes.contains(temp.toString()), "Don't put a local absolute path in a shared project");
        assertPackages();
    }

    @Test
    void zipWithAnOldEncodingIsReadAsOneMod() throws Exception {
        Path zip = temp.resolve("download.zip");
        try (var output = new ZipOutputStream(Files.newOutputStream(zip))) {
            put(output, "Café Pack/mod.json", "{\"Metadata\":{\"Name\":\"Café\",\"ModVersion\":\"Beta\"}}".getBytes(Charset.forName("windows-1252")));
            put(output, "Café Pack/audio/audio_replacements.json", "{\"01\":{\"File\":\"a.ogg\",\"Type\":\"Music\"}}".getBytes(StandardCharsets.UTF_8));
            put(output, "Café Pack/audio/a.ogg", Files.readAllBytes(SILENCE));
            put(output, "__MACOSX/Café Pack/mod.json", new byte[] {0, 1});
        }
        String console = run(0, "import-air", zip.toString(), "--out", out.toString());
        assertTrue(console.startsWith("Imported \"Café\" into"), console);
        assertFalse(console.contains("not the complete mod"), console);
        ModManifest manifest = manifest();
        assertEquals("cafe-pack", manifest.id());
        assertEquals("1.0.0", manifest.version().toString());
        String notes = notes();
        assertTrue(notes.contains("The version \"Beta\" became 1.0.0"), notes);
        assertTrue(notes.contains("Add yourself to `authors`") && notes.contains("Write a `description`"), notes);
        assertPackages();
    }

    @Test
    void refusalsExplainThemselvesAndWriteNothing() throws Exception {
        assertRefused("There is no mod.json here, so this isn't a Sonic 3 A.I.R. mod.");

        write("mod.json", "{\"Metadata\":{\"Name\":\"Neon\"}}");
        assertRefused("\"Neon\" was not imported. There is no music or art in it.");

        write("rawdata/changes.json", "{\"pal\":{\"File\":\"p.bin\",\"RomInject\":\"0x1000\"},\"aiz1_layout\":{\"File\":\"p.bin\"},\"x\":{\"File\":\"no.bin\",\"RomInject\":\"0\"}}");
        write("rawdata/p.bin", "x");
        assertRefused("OpenGGF can't use anything in it.\n- 1 ROM change: `pal`. OpenGGF doesn't patch the ROM.\n- 1 level file: `aiz1_layout`.");

        write("sprites/sonic.json", "{\"character_sonic_0x01\":{\"File\":\"s.png\",\"Center\":\"4,4\"}}");
        Files.write(mod.resolve("sprites/s.png"), png(8, 8, 0xFF2040E0));
        assertRefused("Run the command again with --rom and your Sonic 3 & Knuckles ROM.");

        write("scripts/main.lemon", "// code");
        assertRefused("It uses A.I.R. scripts, and OpenGGF cannot run them.");
        Files.delete(mod.resolve("scripts/main.lemon"));

        Path second = Files.createDirectories(temp.resolve("both/two"));
        Files.createDirectories(temp.resolve("both/one"));
        Files.writeString(second.resolve("mod.json"), "{}");
        Files.writeString(temp.resolve("both/one/mod.json"), "{}");
        mod = temp.resolve("both");
        assertRefused("There are 2 mods here:\n  one/\n  two/");

        assertTrue(run(1, "import-air", second.toString(), "--out", out.toString(), "--force", "yes").contains("Invalid flag for import-air"));
        Files.createDirectory(out);
        assertTrue(importAir(1).contains("There are 2 mods here"));
        assertTrue(run(1, "import-air", second.toString(), "--out", out.toString()).contains("There is already something at"));
    }

    @Test
    void partsWithNoSlotAreNamedInTheReport() throws Exception {
        write("mod.json", "{\"Metadata\":{\"Name\":\"Neon\"},\"OtherMods\":{\"base\":{\"DisplayName\":\"Base Art\",\"IsRequired\":\"1\"},\"nice\":{\"IsRequired\":\"0\"}}}");
        copyOgg("audio/a.ogg");
        write("audio/audio_replacements.json", "{\"01\":{\"File\":\"a.ogg\",\"Type\":\"Music\"}}");
        Files.createDirectories(mod.resolve("sprites"));
        Files.write(mod.resolve("sprites/s.png"), png(8, 8, 0xFF2040E0));
        Files.write(mod.resolve("sprites/bad.bmp"), new byte[60]);
        write("sprites/all.json", """
                { "hud_digit_1": {"File":"s.png"}, "character_supersonic_0x02": {"File":"s.png"}, "0x012345": {"File":"s.png"},
                  "monitor_s3_intact": {"File":"s.png"}, "monitor_s2_intact": {"File":"s.png"}, "my_thing": {"File":"s.png"},
                  "signpost_sonic": {"File":"bad.bmp"}, "ring_1": {"File":"gone.png"} }""");
        write("palettes/character_palette_sonic.png", "");
        String console = importAir(0);
        assertTrue(console.contains("Missing: 1 monitor sprite, 1 Super Sonic pose, 1 HUD sprite, 1 object sprite, "
                + "1 unreadable sprite, 1 palette, 1 required mod."), console);
        assertTrue(console.contains("Left out: 2 A.I.R.-only sprites, 1 unused sprite."), console);
        String notes = notes();
        assertTrue(notes.contains("Redraw these too: `monitor_icon_static`"), notes);
        assertTrue(notes.contains("`Base Art`. It needs an OpenGGF version of its own."), notes);
    }

    @Test
    void bmpSheetsKeepTheirPaletteNumbersAndDrawingPoint() throws Exception {
        write("mod.json", "{}");
        Files.createDirectories(mod.resolve("sprites"));
        // Colour 16 and 255 are clear. The bottom row comes first in the file.
        Files.write(mod.resolve("sprites/s.bmp"), bmp(4, 2, 16, 3, 5, 255, 16, 16, 40, 16));
        write("sprites/s.json", "{\"a\":{\"File\":\"s.bmp\",\"Rect\":\"1,0,9,2\",\"Center\":\"1,5\"},\"b\":{\"File\":\"s.bmp\",\"Rect\":\"0,1,2,1\"}}");
        try (AirMod opened = AirMod.open(mod)) {
            AirSprites sprites = AirSprites.read(opened);
            assertEquals(Map.of(), sprites.broken);
            AirSprites.Picture picture = sprites.pictures.get("a");
            assertArrayEquals(new int[] {3, 5, 0, 40}, picture.pixels());
            assertEquals(List.of(-1, -5, 2, 2), List.of(picture.x(), picture.y(), picture.width(), picture.height()));
            assertTrue(sprites.pictures.get("b").blank());
            // A copy saved as a PNG has the colours of the BMP's palette, give or take the tool's rounding.
            Files.write(mod.resolve("sprites/copy.png"), PngCodec.encode(new PixelImage(4, 1, new int[] {0xFF240000, 0xFF004924, 0, 0xFFFFFFFF})));
            Files.write(mod.resolve("sprites/s.bmp"), withColours(bmp(4, 1, 3, 5, 16, 40), Map.of(3, 0x240000, 5, 0x004824, 40, 0xFCFCFC)));
        }
        write("sprites/s.json", "{\"bmp\":{\"File\":\"s.bmp\"},\"png\":{\"File\":\"copy.png\"}}");
        try (AirMod opened = AirMod.open(mod)) {
            assertNotEquals(AirSprites.read(opened).pictures.get("bmp").fingerprint(), AirSprites.read(opened).pictures.get("png").fingerprint());
            AirSprites coloured = AirSprites.read(opened, true);
            assertEquals(coloured.pictures.get("bmp").fingerprint(), coloured.pictures.get("png").fingerprint());
        }
    }

    @Test
    void tilePackingLeavesNoPixelUndrawn() {
        var random = new Random(3);
        for (int round = 0; round < 60; round++) {
            boolean[][] mask = new boolean[8 + random.nextInt(48)][8 + random.nextInt(48)];
            for (int blob = 0; blob < 1 + random.nextInt(5); blob++) {
                int cx = random.nextInt(mask[0].length), cy = random.nextInt(mask.length), radius = 2 + random.nextInt(12);
                for (int y = 0; y < mask.length; y++) for (int x = 0; x < mask[0].length; x++)
                    mask[y][x] |= Math.hypot(x - cx, y - cy) < radius;
            }
            List<AirTilePacker.Piece> pieces = AirTilePacker.pack(mask, 64);
            int[][] covered = new int[mask.length + 64][mask[0].length + 64];
            for (AirTilePacker.Piece piece : pieces) {
                assertTrue(piece.widthTiles() >= 1 && piece.widthTiles() <= 4 && piece.heightTiles() >= 1 && piece.heightTiles() <= 4);
                for (int y = 0; y < piece.heightTiles() * 8; y++) for (int x = 0; x < piece.widthTiles() * 8; x++)
                    if (piece.y() + y >= 0 && piece.x() + x >= 0) covered[piece.y() + y][piece.x() + x]++;
            }
            for (int y = 0; y < mask.length; y++) for (int x = 0; x < mask[0].length; x++)
                if (mask[y][x]) assertTrue(covered[y][x] > 0, "round " + round + " leaves " + x + "," + y + " undrawn");
        }
    }

    @Test
    void aPictureThatCannotFitIsGivenUpQuickly() {
        boolean[][] solid = new boolean[320][320], outline = new boolean[320][320];
        for (int i = 0; i < 320; i++) {
            Arrays.fill(solid[i], true);
            outline[i][0] = outline[i][319] = outline[0][i] = outline[319][i] = true;
        }
        for (boolean[][] mask : List.of(solid, outline)) {
            var pieces = assertTimeoutPreemptively(Duration.ofSeconds(20), () -> AirTilePacker.pack(mask, 64));
            assertTrue(AirTilePacker.tiles(pieces) > 64);
        }
    }

    @Test
    void spritesStopBeforeTheyFillMemory() throws Exception {
        write("mod.json", "{}");
        Files.createDirectories(mod.resolve("sprites"));
        Files.write(mod.resolve("sprites/s.png"), png(64, 64, 0xFF2040E0));
        write("sprites/s.json", "{\"a\":{\"File\":\"s.png\"},\"b\":{\"File\":\"s.png\"},\"c\":{\"File\":\"s.png\"}}");
        // Room for the sheet and two whole copies of it.
        var limits = ModInputLimits.loweringBuilder().maxModValidationBytes(3 * 64 * 64 * 4).build();
        try (AirMod opened = AirMod.open(mod)) {
            AirSprites sprites = AirSprites.read(opened, false, limits);
            assertEquals(java.util.Set.of("a", "b"), sprites.pictures.keySet());
            assertEquals(Map.of("c", "the mod's sprites need too much memory"), sprites.broken);
        }
    }

    @Test
    void theTemplateHashListHoldsHashesOnly() {
        var fingerprints = AirSprites.templateFingerprints();
        assertTrue(fingerprints.size() > 2_000);
        fingerprints.forEach(line -> assertTrue(line.matches("[0-9a-f]{16}"), line));
    }

    // ---- Fixtures -----------------------------------------------------------------------------------

    private void assertRefused(String reason) throws IOException {
        List<Path> before = everything();
        String console = importAir(1);
        assertTrue(console.contains(reason), console);
        assertTrue(console.endsWith("Nothing was written.\n"), console);
        assertEquals(before, everything());
    }

    private List<Path> everything() throws IOException {
        try (var paths = Files.walk(temp)) { return paths.sorted().toList(); }
    }

    private void assertPackages() {
        run(0, "package", "--input", resources().toString(), "--out", temp.resolve("mod.jar").toString(), "--warnings", "error");
    }

    private String importAir(int expected, String... more) {
        var args = new java.util.ArrayList<>(List.of("import-air", mod.toString(), "--out", out.toString()));
        args.addAll(List.of(more));
        return run(expected, args.toArray(String[]::new));
    }

    static String run(int expected, String... args) {
        var bytes = new ByteArrayOutputStream();
        int exit = GgfModCli.run(args, new PrintStream(bytes, true, StandardCharsets.UTF_8));
        String text = bytes.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertEquals(expected, exit, text);
        return text;
    }

    private Path resources() { return out.resolve("src/main/resources"); }
    private String notes() throws IOException { return Files.readString(out.resolve("IMPORT.md")); }
    private ModManifest manifest() throws Exception {
        return new ModManifestParser().parse(Files.readAllBytes(resources().resolve("META-INF/openggf-mod.yaml")));
    }

    private void write(String path, String text) throws IOException {
        Files.createDirectories(mod.resolve(path).getParent());
        Files.writeString(mod.resolve(path), text);
    }

    private void copyOgg(String path) throws IOException {
        Files.createDirectories(mod.resolve(path).getParent());
        Files.copy(SILENCE, mod.resolve(path));
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    static byte[] png(int width, int height, int argb) throws IOException {
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, argb);
        return PngCodec.encode(new PixelImage(width, height, pixels));
    }

    private static byte[] withColours(byte[] bmp, Map<Integer, Integer> palette) {
        palette.forEach((index, colour) -> ByteBuffer.wrap(bmp).order(ByteOrder.LITTLE_ENDIAN).putInt(54 + 4 * index, colour));
        return bmp;
    }

    /** An 8-bit BMP with its rows given top first. */
    static byte[] bmp(int width, int height, int... pixels) {
        int stride = (width + 3) / 4 * 4;
        ByteBuffer file = ByteBuffer.allocate(54 + 1024 + stride * height).order(ByteOrder.LITTLE_ENDIAN);
        file.put((byte) 'B').put((byte) 'M').putInt(file.capacity()).putInt(0).putInt(54 + 1024);
        file.putInt(40).putInt(width).putInt(height).putShort((short) 1).putShort((short) 8).putInt(0);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
            file.put(54 + 1024 + (height - 1 - y) * stride + x, (byte) pixels[y * width + x]);
        return file.array();
    }
}
