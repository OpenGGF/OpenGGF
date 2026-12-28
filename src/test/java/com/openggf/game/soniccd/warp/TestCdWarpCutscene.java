package com.openggf.game.soniccd.warp;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Frame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestCdWarpCutscene {
    @Test
    void everyAspectKeepsTheNativeTunnelBehindTheRunnerAndFillsBothSides() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var program = new CdWarpCutscene(CdWarpCutscene.assets(disc), 0);
            while (program.frames() < 175) program.frame(0);
            var nativeFrame = program.screen();
            assertFalse(nativeFrame.sprites().isEmpty());
            for (var aspect : WidescreenAspect.values()) {
                int width = aspect.pixelWidth();
                int inset = (width - 320) / 2;
                var wide = program.screen(width);
                assertEquals(width, wide.width());
                assertEquals(nativeFrame.vscrollB(), wide.vscrollB());
                assertEquals(nativeFrame.sprites().size(), wide.sprites().size());
                for (int i = 0; i < wide.sprites().size(); i++) {
                    var original = nativeFrame.sprites().get(i);
                    assertEquals(original.x() + inset, wide.sprites().get(i).x());
                    assertEquals(original.y(), wide.sprites().get(i).y());
                }
                for (int y = 0; y < 224; y += 8) {
                    for (int x = 0; x < 320; x += 8) {
                        assertEquals(background(nativeFrame, x, y), background(wide, inset + x, y),
                                aspect + " native picture");
                    }
                    for (int x = 0; x < inset; x += 8) {
                        assertNotEquals(0, background(wide, x, y) & 0x7ff, aspect + " left");
                        assertNotEquals(0, background(wide, width - 8 - x, y) & 0x7ff, aspect + " right");
                    }
                }
            }
        }
    }

    private static int background(Frame frame, int x, int y) {
        int row = ((y + frame.vscrollB()) & 255) / 8;
        int column = ((x - frame.scrollB().applyAsInt(y)) & 511) / 8;
        return frame.planeB()[row * 64 + column];
    }
}
