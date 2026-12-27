package com.openggf.game.sonic2.objects;

import com.openggf.graphics.GraphicsManager;
import com.openggf.level.PatternDesc;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpritePieceRenderer;

/** Draw mappings that address the stage's resident patterns, starting at tile zero. */
final class Sonic2LevelArtRenderer {
    private Sonic2LevelArtRenderer() { }

    static void draw(GraphicsManager graphics, SpriteMappingFrame frame, int x, int y,
                     int palette, boolean hFlip, boolean vFlip) {
        SpritePieceRenderer.renderPieces(frame.pieces(), x, y, 0, palette, hFlip, vFlip,
                (index, h, v, line, px, py) -> {
                    int descriptor = (index & 0x7FF) | (h ? 0x800 : 0) | (v ? 0x1000 : 0)
                            | ((line & 3) << 13);
                    graphics.renderPattern(new PatternDesc(descriptor), px, py);
                });
    }
}
