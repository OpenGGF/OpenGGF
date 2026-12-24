package com.openggf.game.soniccd.special;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;

import static com.openggf.game.soniccd.special.CdSpecialStageFloorSides.TILE_EDGE;

/** Draws the extra floor columns with the stage picture's current palette. */
final class CdSpecialStageFloorSidesRenderer {
    private static final int PATTERN_BASE = PatternAtlasRange.SPECIAL_STAGE_PLAYFIELD.base();
    private static final int FLOOR_TOP = 128;
    private final Pattern pattern = new Pattern();
    private final PatternDesc floor = new PatternDesc(0x2000);
    private final byte[] tile = new byte[32];
    private CdSpecialStageFloorSides uploaded;

    void reset() { uploaded = null; }

    void draw(GraphicsManager graphics, int nativeOrigin, CdSpecialStageFloorSides sides) {
        if (sides == null) return;
        if (sides != uploaded) upload(graphics, sides);
        graphics.beginPatternBatch();
        int id = drawSide(graphics, nativeOrigin - sides.width(), sides, PATTERN_BASE);
        drawSide(graphics, nativeOrigin + CdStampFloor.IMAGE_WIDTH, sides, id);
        graphics.flushPatternBatch();
        graphics.flushScreenSpace();
    }

    /** A new floor changes every tile of both sides, so they go up in one atlas batch. */
    private void upload(GraphicsManager graphics, CdSpecialStageFloorSides sides) {
        graphics.beginPatternAtlasBatch();
        try {
            int id = uploadSide(graphics, sides, false, PATTERN_BASE);
            uploadSide(graphics, sides, true, id);
        } finally {
            graphics.endPatternAtlasBatch();
        }
        uploaded = sides;
    }

    private int uploadSide(GraphicsManager graphics, CdSpecialStageFloorSides sides, boolean right, int id) {
        for (int y = 0; y < CdStampFloor.IMAGE_HEIGHT; y += TILE_EDGE) {
            for (int x = 0; x < sides.width(); x += TILE_EDGE) {
                sides.readTile(right, x, y, tile);
                pattern.fromSegaFormat(tile);
                graphics.cachePatternTexture(pattern, id++);
            }
        }
        return id;
    }

    private int drawSide(GraphicsManager graphics, int origin, CdSpecialStageFloorSides sides, int id) {
        for (int y = 0; y < CdStampFloor.IMAGE_HEIGHT; y += TILE_EDGE) {
            for (int x = 0; x < sides.width(); x += TILE_EDGE) {
                graphics.renderPatternWithId(id++, floor, origin + x, FLOOR_TOP + y);
            }
        }
        return id;
    }
}
