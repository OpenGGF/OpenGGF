package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

class TestCdStageGraphics {
    @Test
    void onlyTheLiveLoadPublishesTheDecodedTilesInOneBatch() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var loader = new CdStageLoader(disc);
            var stage = CdStagePayload.R41A;
            int zone = SonicCdZoneRegistry.zoneIndex(stage);
            var image = loader.readStage(stage);
            var graphics = new StageGraphics();
            try (var services = mockStatic(GameServices.class)) {
                services.when(GameServices::graphics).thenReturn(graphics);
                loader.load(stage, image, zone, false);
                assertTrue(graphics.tiles.isEmpty());
                assertTrue(graphics.palettes.isEmpty());
                assertEquals(0, graphics.batches);

                var level = loader.load(stage, image, zone, true);
                assertEquals(1, graphics.batches);
                assertFalse(graphics.writing);
                assertEquals(level.getPaletteCount(), graphics.palettes.size());
                assertEquals(level.getPatternCount(), graphics.tiles.size());
                for (int i = 0; i < level.getPaletteCount(); i++) assertSame(level.getPalette(i), graphics.palettes.get(i));
                for (int i = 0; i < level.getPatternCount(); i++) assertSame(level.getPattern(i), graphics.tiles.get(i));
            }
        }
    }

    private static final class StageGraphics extends GraphicsManager {
        final List<Pattern> tiles = new ArrayList<>();
        final List<Palette> palettes = new ArrayList<>();
        int batches;
        boolean writing;

        @Override public boolean isGlInitialized() { return true; }

        @Override public void cachePaletteTexture(Palette palette, int line) {
            assertEquals(palettes.size(), line);
            palettes.add(palette);
        }

        @Override public void beginPatternAtlasBatch() {
            assertFalse(writing);
            writing = true;
            batches++;
        }

        @Override public void cachePatternTexture(Pattern tile, int id) {
            assertTrue(writing, "unbatched stage tile " + id);
            assertEquals(tiles.size(), id);
            tiles.add(tile);
        }

        @Override public void endPatternAtlasBatch() {
            assertTrue(writing);
            writing = false;
        }
    }
}
