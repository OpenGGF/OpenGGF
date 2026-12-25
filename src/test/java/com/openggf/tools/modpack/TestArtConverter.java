package com.openggf.tools.modpack;

import com.openggf.tools.modsdk.GgfModCli;
import com.openggf.tools.modsdk.PlayableSheetWriter;
import com.openggf.level.objects.BakedSheetReader;
import com.openggf.io.ModInputLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestArtConverter {
    @TempDir Path temp;

    @Test
    void convertsExactPalettePngAndOrderedPieceToCanonicalSheet() throws Exception {
        Path png = temp.resolve("art.png");
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            image.setRGB(x, y, (x + y) % 2 == 0 ? 0xff000000 : 0xffffffff);
        }
        ImageIO.write(image, "png", png.toFile());
        Path yaml = temp.resolve("sheet.yaml");
        Files.writeString(yaml, manifest(0, 0, 8, 8));
        Path output = temp.resolve("art.ggfsheet");

        ArtConverter.Result result = new ArtConverter().convert(png, yaml, output);
        BakedSheetReader.BakedSheet sheet = BakedSheetReader.read(Files.readAllBytes(output));

        assertEquals(1, result.patternCount());
        assertEquals(1, sheet.frames().size());
        assertEquals(0, sheet.patterns()[0].getPixel(0, 0));
        assertEquals(1, sheet.patterns()[0].getPixel(1, 0));
        assertEquals(0, sheet.frames().getFirst().mapping().pieces().getFirst().tileIndex());
        assertEquals(0x0EEE, sheet.palette().orElseThrow().colors()[1]);
    }

    @Test
    void emitsMultiTilePiecePatternsInGenesisColumnMajorOrder() throws Exception {
        int[] colors = {
                0xff240000, 0xff490000,
                0xff6d0000, 0xff920000,
                0xffb60000, 0xffdb0000
        };
        BufferedImage image = new BufferedImage(16, 24, BufferedImage.TYPE_INT_ARGB);
        for (int tileY = 0; tileY < 3; tileY++) {
            for (int tileX = 0; tileX < 2; tileX++) {
                int color = colors[tileY * 2 + tileX];
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) {
                        image.setRGB(tileX * 8 + x, tileY * 8 + y, color);
                    }
                }
            }
        }
        Path png = temp.resolve("column-major.png");
        ImageIO.write(image, "png", png.toFile());
        Path yaml = temp.resolve("column-major.yaml");
        Files.writeString(yaml, columnMajorManifest());
        Path output = temp.resolve("column-major.ggfsheet");

        new ArtConverter().convert(png, yaml, output);
        BakedSheetReader.BakedSheet sheet = BakedSheetReader.read(Files.readAllBytes(output));

        assertEquals(6, sheet.patterns().length);
        assertArrayEquals(new int[]{1, 3, 5, 2, 4, 6},
                java.util.Arrays.stream(sheet.patterns())
                        .mapToInt(pattern -> pattern.getPixel(0, 0))
                        .toArray());
    }

    @Test
    void rejectsNonAlignedImageOutOfBoundsPieceAndReportsEveryOffPalettePixel() throws Exception {
        Path yaml = temp.resolve("sheet.yaml");
        Files.writeString(yaml, manifest(0, 0, 8, 8));
        Path odd = temp.resolve("odd.png");
        ImageIO.write(new BufferedImage(9, 8, BufferedImage.TYPE_INT_ARGB), "png", odd.toFile());
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> new ArtConverter().convert(odd, yaml, temp.resolve("odd.ggfsheet")))
                .getMessage().contains("multiple of 8"));

        BufferedImage valid = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Path png = temp.resolve("valid.png"); ImageIO.write(valid, "png", png.toFile());
        Files.writeString(yaml, manifest(8, 0, 8, 8));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> new ArtConverter().convert(png, yaml, temp.resolve("oob.ggfsheet")))
                .getMessage().contains("outside image"));

        valid.setRGB(0, 0, 0xff123456); valid.setRGB(1, 0, 0xff654321); ImageIO.write(valid, "png", png.toFile());
        Files.writeString(yaml, manifest(0, 0, 8, 8));
        String message = assertThrows(IllegalArgumentException.class,
                () -> new ArtConverter().convert(png, yaml, temp.resolve("bad.ggfsheet"))).getMessage();
        assertTrue(message.contains("(0,0)=#123456"), message);
        assertTrue(message.contains("(1,0)=#654321"), message);
    }

    @Test void enforcesInjectedMetadataAndPredecodeImageLimitsAndUnknownFields() throws Exception {
        Path png=temp.resolve("wide.png");ImageIO.write(new BufferedImage(16,8,BufferedImage.TYPE_INT_ARGB),"png",png.toFile());
        Path yaml=temp.resolve("limits.yaml");Files.writeString(yaml,manifest(0,0,8,8));
        assertTrue(assertThrows(Exception.class,()->new ArtConverter(ModInputLimits.loweringBuilder()
                .maxImageWidth(8).build()).convert(png,yaml,temp.resolve("x"))).getMessage().contains("image limits"));
        assertTrue(assertThrows(Exception.class,()->new ArtConverter(ModInputLimits.loweringBuilder()
                .maxMetadataBytes(32).build()).convert(png,yaml,temp.resolve("y"))).getMessage().contains("metadata byte limit"));
        Path valid=temp.resolve("eight.png");ImageIO.write(new BufferedImage(8,8,BufferedImage.TYPE_INT_ARGB),"png",valid.toFile());
        Files.writeString(yaml,manifest(0,0,8,8)+"unknownField: true\n");
        assertThrows(Exception.class,()->new ArtConverter().convert(valid,yaml,temp.resolve("z")));
    }

    @Test void capsOffPaletteDiagnosticsAndNeverOverwritesOrLeavesPartialOutput() throws Exception {
        BufferedImage image=new BufferedImage(8,8,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<8;y++)for(int x=0;x<8;x++)image.setRGB(x,y,0xff000000|((y*8+x+1)*0x010203));
        Path png=temp.resolve("many.png");ImageIO.write(image,"png",png.toFile());Path yaml=temp.resolve("many.yaml");
        Files.writeString(yaml,manifest(0,0,8,8));Path output=temp.resolve("many.ggfs");
        String message=assertThrows(Exception.class,()->new ArtConverter().convert(png,yaml,output)).getMessage();
        assertTrue(message.contains("more offending pixels"),message);assertTrue(message.length()<2500);assertFalse(Files.exists(output));

        BufferedImage valid=new BufferedImage(8,8,BufferedImage.TYPE_INT_ARGB);Path validPng=temp.resolve("ok.png");
        ImageIO.write(valid,"png",validPng.toFile());Files.writeString(output,"keep");
        assertThrows(Exception.class,()->new ArtConverter().convert(validPng,yaml,output));
        assertEquals("keep",Files.readString(output));
    }

    @Test void targetCreatedAtPublicationBoundaryIsNeverReplaced() throws Exception {
        BufferedImage valid=new BufferedImage(8,8,BufferedImage.TYPE_INT_ARGB);Path png=temp.resolve("race.png");
        ImageIO.write(valid,"png",png.toFile());Path yaml=temp.resolve("race.yaml");Files.writeString(yaml,manifest(0,0,8,8));
        Path output=temp.resolve("race.ggfs");ArtConverter converter=new ArtConverter(ModInputLimits.production(),()->{
            try{Files.writeString(output,"competitor");}catch(Exception error){throw new RuntimeException(error);}});
        assertThrows(Exception.class,()->converter.convert(png,yaml,output));assertEquals("competitor",Files.readString(output));
        try(var files=Files.list(temp)){assertFalse(files.anyMatch(p->p.getFileName().toString().startsWith(".ggfmod-art-")));}
    }

    @Test
    void playableConversionEmitsPositionedMultiFrameDplcsAndCostWarning() throws Exception {
        BufferedImage image = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
        Path png = temp.resolve("playable.png");
        ImageIO.write(image, "png", png.toFile());
        Path yaml = temp.resolve("playable.yaml");
        String secondFrame = """
                  - delay: 7
                    pieces:
                      - sourceX: 8
                        sourceY: 0
                        widthPixels: 8
                        heightPixels: 8
                        xOffset: 0
                        yOffset: 0
                        hFlip: false
                        vFlip: false
                        paletteIndex: 0
                        priority: false
                """;
        Files.writeString(yaml, manifest(0, 0, 8, 8) + secondFrame + "\nanimations:\n  WAIT: { frames: [0, 1], durations: [1, 7], end: loop-back, loopBackSteps: 1 }\n"
                + "  WALK: { frames: [0, 1], speedDriven: true, end: loop, slopes: [[0, 1], [1, 0], [0, 0], [1, 1]] }\n"
                + "  DUCK: { frames: [0, 1], durations: [2, 2], end: hold }\n"
                + "  HURT: { frames: [1], durations: [4], end: next, next: WAIT }\n");
        Path output = temp.resolve("playable.ggfp");
        java.io.ByteArrayOutputStream message = new java.io.ByteArrayOutputStream();

        assertEquals(0, GgfModCli.run(new String[]{"convert", "art", "--playable",
                "--image", png.toString(), "--sheet", yaml.toString(),
                "--out", output.toString()}, new java.io.PrintStream(message)));

        var materialized = com.openggf.level.objects.PlayableSheetMaterializer.read(
                Files.readAllBytes(output));
        assertEquals(0, materialized.art().basePatternIndex(),
                "GGFP remains position-independent; runtime rebases mod main art");
        assertEquals(2, materialized.art().bankSize());
        var parsed = com.openggf.level.objects.PlayableSheetReader.read(Files.readAllBytes(output));
        assertEquals(parsed, com.openggf.level.objects.PlayableSheetReader.read(PlayableSheetWriter.write(parsed)));
        var wait = materialized.art().animationSet().getScript(com.openggf.game.CanonicalAnimation.WAIT.ordinal());
        assertEquals(com.openggf.sprites.animation.SpriteAnimationEndAction.LOOP_BACK, wait.endAction());
        assertEquals(7, wait.endParam(), "one authored seven-tick step expands to seven entries");
        assertEquals(com.openggf.sprites.animation.SpriteAnimationEndAction.HOLD,
                materialized.art().animationSet().getScript(com.openggf.game.CanonicalAnimation.DUCK.ordinal()).endAction());
        assertEquals(0xFF, materialized.art().animationSet().getScript(com.openggf.game.CanonicalAnimation.WALK.ordinal()).delay());
        assertEquals(com.openggf.sprites.animation.SpriteAnimationEndAction.SWITCH,
                materialized.art().animationSet().getScript(com.openggf.game.CanonicalAnimation.HURT.ordinal()).endAction());
        assertEquals(0, materialized.art().dplcFrames().get(0).requests().getFirst().destinationOffset());
        assertEquals(1, materialized.art().dplcFrames().get(1).requests().getFirst().destinationOffset());
        assertTrue(message.toString().contains("bank cost=2 patterns"), message.toString());
    }

    @Test
    void playableFlagIsAcceptedOnlyOnceImmediatelyAfterArtSubcommand() {
        assertInvalidPlayableFlag("convert", "art", "--image", "--playable",
                "--sheet", "sheet", "--out", "out");
        assertInvalidPlayableFlag("convert", "art", "--playable", "--playable",
                "--image", "image", "--sheet", "sheet", "--out", "out");
        assertInvalidPlayableFlag("convert", "art", "--image", "image",
                "--playable", "true", "--sheet", "sheet", "--out", "out");
    }

    private static void assertInvalidPlayableFlag(String... args) {
        java.io.ByteArrayOutputStream message = new java.io.ByteArrayOutputStream();
        assertEquals(1, GgfModCli.run(args, new java.io.PrintStream(message)));
        assertTrue(message.toString().contains("Invalid --playable placement"), message.toString());
    }

    private static String manifest(int sourceX, int sourceY, int width, int height) {
        return """
                formatVersion: 1
                paletteLine: 0
                palette: ["#000000", "#FFFFFF", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000"]
                frames:
                  - delay: 5
                    pieces:
                      - sourceX: %d
                        sourceY: %d
                        widthPixels: %d
                        heightPixels: %d
                        xOffset: -4
                        yOffset: -4
                        hFlip: false
                        vFlip: false
                        paletteIndex: 0
                        priority: false
                """.formatted(sourceX, sourceY, width, height);
    }

    private static String columnMajorManifest() {
        return """
                formatVersion: 1
                paletteLine: 0
                palette: ["#000000", "#240000", "#490000", "#6D0000", "#920000", "#B60000", "#DB0000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000", "#000000"]
                frames:
                  - delay: 5
                    pieces:
                      - sourceX: 0
                        sourceY: 0
                        widthPixels: 16
                        heightPixels: 24
                        xOffset: 0
                        yOffset: 0
                        hFlip: false
                        vFlip: false
                        paletteIndex: 0
                        priority: false
                """;
    }
}
