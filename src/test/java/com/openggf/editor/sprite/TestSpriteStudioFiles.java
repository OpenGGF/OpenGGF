package com.openggf.editor.sprite;

import com.openggf.editor.project.SpriteStudioProjects;
import com.openggf.editor.share.SpriteFile;
import com.openggf.editor.sprite.SpriteStudioFiles.Kind;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.platform.image.PixelImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pictures and shared sprites on their way into and out of the studio. */
class TestSpriteStudioFiles {
    @TempDir Path folder;
    private final SpriteStudioSession studio = new SpriteStudioSession(CreationLibrary.EMPTY, library -> { },
            line -> SpriteStudioPalettes.Preset.values()[line].words());

    private void starter(String id) { SpriteStudioStarters.create(studio, SpriteStudioStarters.library().find(id)); }

    /** {@code #} is red, {@code o} is the background's white and {@code .} is clear; every letter is {@code by} pixels wide. */
    private static PixelImage picture(int by, String... rows) {
        int width = rows[0].length() * by, height = rows.length * by;
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) pixels[i] = switch (rows[i / width / by].charAt(i % width / by)) {
            case '#' -> 0xFFDD2200;
            case 'o' -> 0xFFFFFFFF;
            default -> 0;
        };
        return new PixelImage(width, height, pixels);
    }

    private static String[] pad(int size, String... middle) {
        String[] rows = new String[size];
        Arrays.fill(rows, "o".repeat(size));
        for (int i = 0; i < middle.length; i++) {
            int left = (size - middle[i].length()) / 2;
            rows[(size - middle.length) / 2 + i] = "o".repeat(left) + middle[i] + "o".repeat(size - left - middle[i].length());
        }
        return rows;
    }

    @Test
    void enlargedPixelArtGoesBackToOnePixelPerPixelWithoutItsBackground() throws IOException {
        var big = new SpriteStudioImport("ring", picture(4, pad(16, "######", "#oooo#", "#oooo#", "######")));
        assertEquals(4, big.reduction());
        assertTrue(big.clearing());
        var sprite = big.sprite();
        assertEquals(List.of(8, 8), List.of(sprite.width(), sprite.height()));
        long red = countOf(sprite, big), white = 24 - red;
        assertEquals(16, red);
        assertEquals(8, white, "white inside the figure is part of it");
        big.clearing(false);
        assertEquals(16, big.sprite().width(), "keeping the background keeps the whole picture");
    }

    private static long countOf(CreationDefinition sprite, SpriteStudioImport from) {
        int[] colors = from.result().palettes().getFirst().colors();
        long red = 0;
        for (int i = 0; i < sprite.frames().getFirst().length(); i++) {
            int color = sprite.frames().getFirst().pixel(i);
            if (color != 0 && (colors[color] & 0xE00) < 0x800) red++;
        }
        return red;
    }

    @Test
    void separateFiguresBecomeFramesAndABigDrawingIsMadeToFit() throws IOException {
        String gap = "o".repeat(6), figure = "#".repeat(10);
        String row = "oo" + figure + gap + figure + gap + figure + "oo";
        String[] rows = new String[14];
        Arrays.fill(rows, row);
        rows[0] = rows[1] = rows[12] = rows[13] = "o".repeat(row.length());
        var sheet = new SpriteStudioImport("walk", picture(1, rows));
        assertTrue(sheet.sheet());
        assertEquals(3, sheet.sprite().frames().size());
        sheet.sheet(false);
        assertEquals(1, sheet.sprite().frames().size());

        int[] photo = new int[600 * 400];
        for (int i = 0; i < photo.length; i++) photo[i] = 0xFF000000 | i * 7919 & 0xFFFFFF;
        var drawing = new SpriteStudioImport("photo", new PixelImage(600, 400, photo));
        assertTrue(drawing.sprite().width() <= CreationDefinition.MAX_SIZE && drawing.sprite().height() <= CreationDefinition.MAX_SIZE);
        int width = drawing.sprite().width();
        drawing.reduction(drawing.reduction() + 6);
        assertTrue(drawing.sprite().width() < width);
    }

    @Test
    void aPictureJoinsTheOpenSpriteInThatSpritesColours() throws IOException {
        starter("gem");
        var before = studio.library();
        int palette = studio.creation().palette();
        var patch = new SpriteStudioImport("patch", picture(1, pad(16, "########", "########", "########", "########")));
        assertTrue(patch.addToOpen(studio));
        assertTrue(studio.floating(), "it hangs above the picture until it is put down");
        studio.settle();
        assertEquals(palette, studio.creation().palette());
        assertNotEquals(before, studio.library());
        studio.undo();
        while (!studio.library().equals(before) && studio.canUndo()) studio.undo();
        assertEquals(before, studio.library());
    }

    @Test
    void anEnemyIsSharedWithWhatItThrowsInItsColours() throws IOException {
        starter("gem");
        var gem = studio.creation();
        studio.usePalette(2, false);
        int[] gemColors = studio.colors();
        starter("snail");
        var snail = studio.creation();
        studio.behaviour(snail.behaviour().withActions(new CreationBehaviour.Actions(java.util.Map.of(CreationBehaviour.Option.ATTACK, 1), gem.id(), "")));
        Path file = SpriteStudioFiles.save(studio, Kind.SPRITE, folder.resolve("thrower.ogfsprite"));

        // The other project has a gem of its own and other colours in its lines.
        var project = SpriteStudioProjects.open();
        var elsewhere = new SpriteStudioSession(project.creations(), project::setCreations, line -> SpriteStudioPalettes.Preset.values()[3 - line].words());
        SpriteStudioStarters.create(elsewhere, SpriteStudioStarters.library().find("gem"));
        String own = elsewhere.creation().id();
        assertTrue(SpriteStudioFiles.add(elsewhere, SpriteFile.read(file)));
        assertEquals(snail.name(), elsewhere.creation().name(), "the shared sprite opens, not what it throws");
        String thrown = elsewhere.creation().behaviour().actions().target();
        assertNotEquals(own, thrown);
        elsewhere.open(thrown);
        assertEquals(gem.frames(), elsewhere.creation().frames());
        assertArrayEquals(gemColors, elsewhere.colors());
        assertEquals(3, project.creations().creations().size());
    }

    @Test
    void aSharedSpriteComesBackTheSameAndNoFileIsEverReplaced() throws IOException {
        starter("frog");
        var frog = studio.creation();
        Path file = SpriteStudioFiles.suggest(folder, frog.name(), Kind.SPRITE);
        SpriteStudioFiles.save(studio, Kind.SPRITE, file);
        assertThrows(FileAlreadyExistsException.class, () -> SpriteStudioFiles.save(studio, Kind.SPRITE, file));
        assertNotEquals(file, SpriteStudioFiles.suggest(folder, frog.name(), Kind.SPRITE), "the next name is free");

        var project = SpriteStudioProjects.open();
        var elsewhere = new SpriteStudioSession(project.creations(), project::setCreations, line -> SpriteStudioPalettes.Preset.values()[3 - line].words());
        assertTrue(SpriteStudioFiles.add(elsewhere, SpriteFile.read(file)));
        var arrived = elsewhere.creation();
        assertEquals(frog.name(), arrived.name());
        assertEquals(frog.frames(), arrived.frames());
        assertEquals(frog.behaviour(), arrived.behaviour());
        assertArrayEquals(studio.colors(), elsewhere.colors(), "it brings its colours along");
        assertEquals(project.creations(), elsewhere.library());
        elsewhere.undo();
        assertTrue(project.creations().creations().isEmpty());

        Path sheet = SpriteStudioFiles.save(studio, Kind.SHEET, folder.resolve("frog"));
        assertEquals("frog.png", sheet.getFileName().toString());
        var back = SpriteStudioFiles.picture(sheet);
        assertTrue(back.sheet());
        assertEquals(frog.frames().size(), back.sprite().frames().size());
        assertTrue(Files.size(SpriteStudioFiles.save(studio, Kind.PICTURE, folder.resolve("one.png"))) > 0);

        byte[] shared = Files.readAllBytes(file);
        for (Kind kind : Kind.values()) {
            Path taken = Files.writeString(folder.resolve("taken" + kind + kind.extension), "something else");
            assertThrows(FileAlreadyExistsException.class, () -> SpriteStudioFiles.save(studio, kind, taken, false));
            assertEquals("something else", Files.readString(taken));
            assertEquals(taken, SpriteStudioFiles.save(studio, kind, taken, true));
        }
        assertArrayEquals(shared, Files.readAllBytes(folder.resolve("takenSPRITE" + Kind.SPRITE.extension)), "the creator agreed to replace it");
    }
}
