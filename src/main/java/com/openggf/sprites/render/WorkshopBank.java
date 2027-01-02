package com.openggf.sprites.render;

import com.openggf.game.workshop.WorkshopParts;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.ObjectVisualGraphicsAccess;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.level.Pattern;
import com.openggf.level.PatternPackedInternalAccess;
import com.openggf.level.render.SpritePresentationRenderer;

/** Small, level-owned draw cache. Rebind the exact pixels to the admitted sprite table on every draw. */
public final class WorkshopBank {
    private final WorkshopParts parts;
    private ObjectVisualGraphicsAccess.ArtBank lease;
    private int cached = -1;
    private WorkshopParts.Picture picture;
    private boolean released;

    WorkshopBank(WorkshopParts parts) { this.parts = parts; }

    WorkshopParts.Picture prepare(PlayerSpriteRenderer player, int displayed) {
        if (released) return null;
        if (displayed != cached) {
            cached = displayed;
            picture = parts.picture(displayed);
        }
        if (picture == null) return null;
        // Empty cues and partially transferred banks can display older tiles. Never anticipate a transfer.
        var original = picture.original();
        for (var piece : original.mapping().pieces()) {
            int first = player.pieceBase(piece) + piece.tileIndex();
            for (int i = 0; i < piece.widthTiles() * piece.heightTiles(); i++) {
                Pattern live = player.patternAt(first + i);
                Pattern expected = original.tiles()[piece.tileIndex() + i];
                if (live == null) return null;
                for (int w = 0; w < 4; w++) {
                    if (PatternPackedInternalAccess.word(live, w) != PatternPackedInternalAccess.word(expected, w))
                        return null;
                }
            }
        }
        GraphicsManager graphics = player.graphics();
        if (!ObjectVisualGraphicsAccess.validArt(lease, graphics, this)) {
            if (PresentationGraphicsAccess.availablePatternSlots(graphics.getPatternAtlas()) < WorkshopParts.LIMIT)
                return null;
            try {
                lease = ObjectVisualGraphicsAccess.acquireArt(graphics, this, WorkshopParts.LIMIT);
            } catch (IllegalStateException exhausted) {
                return null; // No room for optional art. The native draw still has its own reservation.
            }
        }
        var tiles = picture.dressed().tiles();
        int base = base(graphics);
        graphics.beginPatternAtlasBatch();
        try {
            for (int i = 0; i < tiles.length; i++) graphics.cachePatternTexture(tiles[i], base + i);
        } finally {
            graphics.endPatternAtlasBatch();
        }
        SpritePresentationRenderer.bindPatternBank(graphics, base, tiles);
        return picture;
    }

    int base(GraphicsManager graphics) {
        return ObjectVisualGraphicsAccess.artBase(lease, graphics, this);
    }

    public void release() {
        released = true;
        ObjectVisualGraphicsAccess.releaseArt(lease, this);
        picture = null;
    }
}
