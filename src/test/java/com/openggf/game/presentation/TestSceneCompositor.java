package com.openggf.game.presentation;

import com.openggf.level.Pattern;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.game.presentation.ScenePresentationFrame.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class TestSceneCompositor {
    @Test void clippedFlippedTerrainOccludesSpritesOnlyInItsOwnFrame() {
        var terrain = new Pattern();
        terrain.setPixel(5, 6, (byte) 1);
        terrain.setPixel(4, 5, (byte) 1); // outside the selected scanline
        var sprite = new Pattern();
        sprite.setPixel(2, 1, (byte) 2);
        sprite.setPixel(3, 1, (byte) 2);
        var art = new RomSceneArtCatalog();
        art.addRecipe("test", new Pattern[]{terrain, sprite});
        var foreground = new Tile(Layer.FOREGROUND, new ArtReference("test", 0), 1,
                true, true, true, 0, 0, 8, 8, 1, 2, 0, 255);
        var player = new Tile(Layer.PLAYER, new ArtReference("test", 1), 0,
                false, false, false, 0, 0, 8, 8, 0, 8, 2, 255);
        int[] palette = new int[32];
        int red = palette[17] = 0xFFFF0000, blue = palette[2] = 0xFF0000FF;
        var presenter = new RomSceneViewPresenter(art, null, 2, 2);
        presenter.accept(new ScenePresentationFrame(1, 0, 2, 2, 0, 0, 0,
                palette, List.of(foreground, player), List.of()));
        var first = presenter.image(2, 1);
        presenter.accept(new ScenePresentationFrame(2, 0, 2, 2, 0, 0, 0,
                palette, List.of(player), List.of()));
        assertArrayEquals(new int[]{blue, blue, 0, 0}, presenter.image(2, 1).argb());
        assertArrayEquals(new int[]{red, blue, 0, 0}, first.argb());
    }
}
