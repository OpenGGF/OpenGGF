package com.openggf.level.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.level.objects.ObjectSpriteSheet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A scaled frame stacks its pieces as the unscaled frame does: the first mapping piece in front.
 * Sonic 2's monitor frames list the icon before the case (mappings/sprite/obj26.asm), so drawing
 * them first-to-last hid every icon behind the case's glass.
 */
class TestPatternSpriteRendererScaledOrder {

    @Test
    void scaledFrameDrawsTheFirstPieceInFrontLikeTheNativeFrame() {
        var graphics = new RecordingGraphics();
        // Two overlapping 1x1 pieces: index 0 (the "icon", pattern 0) and index 1 (the "case", pattern 1).
        var sheet = new ObjectSpriteSheet(new Pattern[]{new Pattern(), new Pattern()},
                List.of(new SpriteMappingFrame(List.of(
                        new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0),
                        new SpriteMappingPiece(0, 0, 1, 1, 1, false, false, 0)))), 0, 1);
        var renderer = new PatternSpriteRenderer(sheet, graphics);
        renderer.ensurePatternsCached(graphics, 100);

        renderer.drawFrameIndex(0, 40, 40);
        List<Integer> nativeOrder = List.copyOf(graphics.unscaled);
        renderer.drawFrameIndexScaled(0, 40, 40, false, false, 2f);

        assertEquals(List.of(101, 100), nativeOrder, "native path paints the case, then the icon over it");
        assertEquals(nativeOrder, graphics.scaled, "scaled path keeps the native stacking");
    }

    private static final class RecordingGraphics extends GraphicsManager {
        final List<Integer> unscaled = new ArrayList<>();
        final List<Integer> scaled = new ArrayList<>();
        @Override public void cachePatternTexture(Pattern pattern, int index) { }
        @Override public void updatePatternTexture(Pattern pattern, int index) { }
        @Override public void renderPatternWithId(int index, PatternDesc desc, int x, int y) { unscaled.add(index); }
        @Override public void renderPatternWithIdScaled(int index, PatternDesc desc, float x, float y, float w, float h) {
            scaled.add(index);
        }
    }
}
