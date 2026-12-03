package com.openggf.game.sonic1;

import com.openggf.level.render.SpriteFramePiece;
import org.junit.jupiter.api.Test;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TestSonic1WaterSurfaceMappings {

    @Test
    public void romMappingsMatchMapSurfNormalFrames() {
        List<SpriteMappingFrame> frames = Sonic1WaterSurfaceManager.createRomMappingFrames();
        assertEquals(6, frames.size());

        assertFrame(frames.get(0), 0, false);
        assertFrame(frames.get(1), 8, false);
        assertFrame(frames.get(2), 0, true);
        assertFrame(frames.get(3), 0, false, -0x60, -0x40, -0x20, 0, 0x20, 0x40);
        assertFrame(frames.get(4), 8, false, -0x60, -0x40, -0x20, 0, 0x20, 0x40);
        assertFrame(frames.get(5), 0, true, -0x60, -0x40, -0x20, 0, 0x20, 0x40);
    }

    @Test
    public void baseXMatchesSurfActionAlignmentAndFrameAlternation() {
        assertEquals(0x120, Sonic1WaterSurfaceManager.computeSurfaceBaseX(0x123, 0));
        assertEquals(0x140, Sonic1WaterSurfaceManager.computeSurfaceBaseX(0x123, 1));
        assertEquals(0x0, Sonic1WaterSurfaceManager.computeSurfaceBaseX(0x1F, 2));
        assertEquals(0x20, Sonic1WaterSurfaceManager.computeSurfaceBaseX(0x1F, 3));
    }

    private static void assertFrame(SpriteMappingFrame frame, int tileIndex, boolean hFlip) {
        assertFrame(frame, tileIndex, hFlip, -0x60, -0x20, 0x20);
    }

    private static void assertFrame(SpriteMappingFrame frame, int tileIndex, boolean hFlip, int... expectedX) {
        List<? extends SpriteFramePiece> pieces = frame.pieces();
        assertEquals(expectedX.length, pieces.size());
        for (int i = 0; i < pieces.size(); i++) {
            SpriteMappingPiece piece = (SpriteMappingPiece) pieces.get(i);
            assertEquals(expectedX[i], piece.xOffset());
            assertEquals(-3, piece.yOffset());
            assertEquals(4, piece.widthTiles());
            assertEquals(2, piece.heightTiles());
            assertEquals(tileIndex, piece.tileIndex());
            assertEquals(hFlip, piece.hFlip());
            assertFalse(piece.vFlip());
            assertEquals(0, piece.paletteIndex());
            assertTrue(piece.priority());
        }
    }
}


