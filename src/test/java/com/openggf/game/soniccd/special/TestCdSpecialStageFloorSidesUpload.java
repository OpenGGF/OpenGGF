package com.openggf.game.soniccd.special;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Every new floor changes all the tiles beside it. Uploading them one at a time dropped the
 * widescreen special stage to about 30 frames a second on an Android phone. GL-free and disc-free.
 */
class TestCdSpecialStageFloorSidesUpload {
    private static final int BASE = PatternAtlasRange.SPECIAL_STAGE_PLAYFIELD.base();
    private static final int TILES = 2 * 9 * 12; // two 72 x 96 sides

    @Test
    void aNewFloorGoesUpInOneBatchBeforeItIsDrawnAndIsNotSentTwice() {
        RecordingGraphics graphics = new RecordingGraphics();
        CdSpecialStageFloorSides sides = mock(CdSpecialStageFloorSides.class);
        when(sides.width()).thenReturn(72);
        CdSpecialStageFloorSidesRenderer renderer = new CdSpecialStageFloorSidesRenderer();

        List<String> draws = new ArrayList<>();
        for (int tile = 0; tile < TILES; tile++) draws.add("draw " + (BASE + tile));
        List<String> first = new ArrayList<>();
        first.add("atlas begin");
        for (int tile = 0; tile < TILES; tile++) first.add("cache " + (BASE + tile));
        first.add("atlas end");
        first.addAll(draws);

        renderer.draw(graphics, 72, sides);
        assertEquals(first, graphics.events);

        graphics.events.clear();
        renderer.draw(graphics, 72, sides);
        assertEquals(draws, graphics.events);
    }

    private static final class RecordingGraphics extends GraphicsManager {
        final List<String> events = new ArrayList<>();

        @Override public void beginPatternAtlasBatch() { events.add("atlas begin"); }
        @Override public void endPatternAtlasBatch() { events.add("atlas end"); }
        @Override public void cachePatternTexture(Pattern pattern, int id) { events.add("cache " + id); }
        @Override public void beginPatternBatch() { }
        @Override public void renderPatternWithId(int id, PatternDesc desc, int x, int y) { events.add("draw " + id); }
        @Override public void flushPatternBatch() { }
        @Override public void flushScreenSpace() { }
    }
}
