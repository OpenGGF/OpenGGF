package com.openggf.editor.share;

import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestSpriteFile {
    @TempDir Path tempDir;

    @Test
    void roundTripExtractAndMergeWithFreshIdsAndPaletteReuse() throws Exception {
        CreationPalette palA = palette("Warm", 0x000E, 0x00AE);
        CreationPalette palB = palette("Cool", 0x0E00, 0x0EE0);
        CreationDefinition bot = creation("bot", "Patrol Bot", CreationDefinition.CUSTOM_PALETTE);
        CreationDefinition gem = creation("gem", "Star Gem", CreationDefinition.CUSTOM_PALETTE + 1);
        CreationLibrary source = new CreationLibrary(List.of(palA, palB), List.of(bot, gem));

        // Extract only gem: compacts palette index from 5 -> 4.
        SpriteFile subset = SpriteFile.extract(source, List.of("gem"), "Ada", "Collectible star");
        assertEquals(1, subset.library().palettes().size());
        assertEquals(CreationDefinition.CUSTOM_PALETTE, subset.library().creations().getFirst().palette());

        Path out = tempDir.resolve("pack.ogfsprite");
        SpriteFile.write(out, subset);
        SpriteFile readBack = SpriteFile.read(out);
        assertEquals(subset, readBack);

        // Merge back into source: id "gem" collides -> "gem-2"; identical Cool palette is reused.
        SpriteFile.MergeResult merged = SpriteFile.mergeInto(source, readBack.library());
        assertEquals(List.of("gem-2"), merged.addedIds());
        assertEquals(1, merged.reusedPalettes());
        assertEquals(0, merged.addedPalettes());
        assertEquals(2, merged.library().palettes().size());
        assertEquals(CreationDefinition.CUSTOM_PALETTE + 1, merged.library().find("gem-2").palette());

        // Merging a brand-new palette adds it to the next slot.
        CreationPalette palC = palette("Forest", 0x00E0, 0x0080);
        CreationLibrary incomingNew = new CreationLibrary(List.of(palC), List.of(creation("bot", "Moss Bot", CreationDefinition.CUSTOM_PALETTE)));
        SpriteFile.MergeResult mergedNew = SpriteFile.mergeInto(merged.library(), incomingNew);
        assertEquals(List.of("bot-2"), mergedNew.addedIds());
        assertEquals(0, mergedNew.reusedPalettes());
        assertEquals(1, mergedNew.addedPalettes());
        assertEquals(3, mergedNew.library().palettes().size());
        assertEquals(CreationDefinition.CUSTOM_PALETTE + 2, mergedNew.library().find("bot-2").palette());
    }

    @Test
    void spritesKeepTheirOwnShotsWhateverTheOrderAndTheProjectsIds() throws Exception {
        CreationPalette warm = palette("Warm", 0x000E, 0x00AE);
        CreationPalette cool = palette("Cool", 0x0E00, 0x0EE0);
        CreationDefinition spark = creation("spark", "Spark", CreationDefinition.CUSTOM_PALETTE + 1);
        CreationDefinition shot = linked(creation("shot", "Shot", CreationDefinition.CUSTOM_PALETTE + 1), "", "spark");
        CreationDefinition enemy = linked(creation("enemy", "Enemy", CreationDefinition.CUSTOM_PALETTE), "shot", "spark");
        // The enemy stands before what it throws.
        CreationLibrary source = new CreationLibrary(List.of(warm, cool), List.of(creation("gem", "Gem", 0), enemy, shot, spark));

        SpriteFile file = SpriteFile.decode(SpriteFile.extract(source, List.of("enemy"), "", "Enemy").encode());
        assertEquals(List.of("enemy", "shot", "spark"), file.library().creations().stream().map(CreationDefinition::id).toList(),
                "what it sends out comes along, and nothing else");

        CreationLibrary project = new CreationLibrary(List.of(), List.of(creation("shot", "Another shot", 0), creation("enemy-2", "Another enemy", 0),
                creation("enemy", "Enemy", 0)));
        SpriteFile.MergeResult merged = SpriteFile.mergeInto(project, file.library());
        assertEquals(List.of("enemy-3", "shot-2", "spark"), merged.addedIds());
        assertEquals("shot-2", merged.library().find("enemy-3").behaviour().actions().target());
        assertEquals("spark", merged.library().find("enemy-3").behaviour().actions().result());
        assertEquals("spark", merged.library().find("shot-2").behaviour().actions().result());
        assertEquals(project.creations(), merged.library().creations().subList(0, 3));
        assertArrayEquals(cool.colors(), merged.library().palettes().get(
                merged.library().find("shot-2").palette() - CreationDefinition.CUSTOM_PALETTE).colors());
    }

    private static CreationDefinition linked(CreationDefinition sprite, String thrown, String left) {
        return new CreationDefinition(sprite.id(), sprite.name(), sprite.width(), sprite.height(), sprite.palette(), sprite.frames(),
                sprite.animations(), sprite.hitbox(), sprite.behaviour().withActions(new CreationBehaviour.Actions(java.util.Map.of(), thrown, left)));
    }

    @Test
    void mergeReportsClearCapacityErrorsForPalettesCreationsAndTiles() throws Exception {
        // Fill all 8 custom palettes.
        List<CreationPalette> fullPalettes = new ArrayList<>();
        for (int i = 0; i < CreationLibrary.MAX_PALETTES; i++) {
            int color = (((i + 1) & 7) << 1) | (i >= 7 ? 0x0020 : 0);
            fullPalettes.add(palette("Pal " + i, color, 0x0EEE));
        }
        CreationLibrary fullPalLib = new CreationLibrary(fullPalettes, List.of());
        CreationLibrary extraPal = new CreationLibrary(
                List.of(palette("Extra", 0x00E0, 0x0E00)),
                List.of(creation("one", "One", CreationDefinition.CUSTOM_PALETTE)));
        IOException palErr = assertThrows(IOException.class, () -> SpriteFile.mergeInto(fullPalLib, extraPal));
        assertTrue(palErr.getMessage().contains("8") && palErr.getMessage().contains("colour set"), palErr.getMessage());

        // Fill all 64 creations.
        List<CreationDefinition> fullCreations = new ArrayList<>();
        for (int i = 0; i < CreationLibrary.MAX_CREATIONS; i++) {
            fullCreations.add(creation("s-" + i, "Sprite " + i, 0));
        }
        CreationLibrary fullCreationLib = new CreationLibrary(List.of(), fullCreations);
        CreationLibrary oneMore = new CreationLibrary(List.of(), List.of(creation("extra", "Extra", 0)));
        IOException countErr = assertThrows(IOException.class, () -> SpriteFile.mergeInto(fullCreationLib, oneMore));
        assertTrue(countErr.getMessage().contains("64"), countErr.getMessage());
    }

    @Test
    void rejectsHostileAndMalformedSpriteFiles() throws Exception {
        String validJson = new String(new SpriteFile("Ada", "Pack",
                new CreationLibrary(List.of(), List.of(creation("ok", "Ok", 0)))).encode(), StandardCharsets.UTF_8);

        for (String broken : List.of(
                validJson.replace("\"version\":1", "\"version\":2"),
                validJson.replace("\"OpenGGFSpriteFile\"", "\"OtherFormat\""),
                validJson.replace("\"author\":\"Ada\"", "\"author\":\"Ada\",\"extra\":true"),
                validJson.replace("\"author\":\"Ada\"", "\"author\":\"Ada\",\"author\":\"Dup\""),
                validJson + " {}",
                validJson.substring(0, validJson.length() / 2),
                "{\"format\":\"OpenGGFSpriteFile\",\"version\":1,\"author\":\"\",\"description\":\"\",\"library\":{\"palettes\":[],\"creations\":[]}}"
        )) {
            assertThrows(IOException.class, () -> SpriteFile.decode(broken.getBytes(StandardCharsets.UTF_8)),
                    "Should reject malformed input: " + broken);
        }

        // Invalid UTF-8 bytes rejected.
        assertThrows(IOException.class, () -> SpriteFile.decode(new byte[]{(byte) 0xFF, (byte) 0xFE, 0x7B}));
    }

    @Test
    void renderThumbnailSheetProducesVisiblePreviewPixels() {
        CreationPalette pal = palette("Warm", 0x000E, 0x00AE);
        CreationLibrary lib = new CreationLibrary(List.of(pal), List.of(
                creation("a", "A", CreationDefinition.CUSTOM_PALETTE),
                creation("b", "B", CreationDefinition.CUSTOM_PALETTE)));
        var sheet = SpriteFile.renderThumbnailSheet(lib);
        assertTrue(sheet.getWidth() >= 32 && sheet.getHeight() >= 32);
        boolean sawBright = false;
        for (int argb : sheet.pixels()) {
            if (((argb >> 16) & 0xFF) > 180) { sawBright = true; break; }
        }
        assertTrue(sawBright, "Thumbnail sheet must render sprite pixels");
    }

    private static CreationPalette palette(String name, int c1, int c2) {
        int[] colors = new int[16];
        colors[1] = c1;
        colors[2] = c2;
        return new CreationPalette(name, colors);
    }

    private static CreationDefinition creation(String id, String name, int paletteSlot) {
        byte[] pixels = new byte[16 * 16];
        pixels[0] = 1;
        pixels[17] = 2;
        return new CreationDefinition(id, name, 16, 16, paletteSlot,
                List.of(new CreationDefinition.Frame(pixels)),
                List.of(new CreationDefinition.Animation(CreationDefinition.Role.IDLE,
                        CreationDefinition.Loop.LOOP, List.of(new CreationDefinition.Step(0, 8)))),
                new CreationDefinition.Hitbox(0, 0, 16, 16),
                new CreationBehaviour.Enemy(CreationBehaviour.Movement.WALK, 16, 64, true, 1));
    }
}
