package com.openggf.mods.ui;

import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Sonic 2's ROM lettering reaches mod overlays through the host module, in the shape each face promises. */
@RequiresRom(SonicGame.SONIC_2)
class TestNativeLettering {
    private final Sonic2GameModule module = new Sonic2GameModule();
    private final StubObjectServices services = new StubObjectServices() {
        @Override public Rom rom() {
            try { return GameServices.rom().getRom(); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        }
        @Override public <T> T gameService(Class<T> type) { return module.getGameService(type); }
    };

    @Test
    void everyFaceDecodesItsCharsetAtItsNativeHeight() {
        assertFace(NativeLettering.Face.MENU, 8, "0123456789*@:.ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertFace(NativeLettering.Face.HUD_DIGITS, 16, "0123456789:");
        assertFace(NativeLettering.Face.HUD_LABELS, 16, "SCORINGTME");
        NativeLettering title = NativeLettering.load(services, NativeLettering.Face.TITLE_CARD);
        assertNotNull(title);
        assertEquals(16, title.height());
        assertTrue(title.has('E') && title.has('Z'));
    }

    @Test
    void drawEmitsOnlyOpaqueIndicesInsideTheGlyphBox() {
        NativeLettering menu = NativeLettering.load(services, NativeLettering.Face.MENU);
        assertNotNull(menu);
        int[] colours = new int[16];
        for (int i = 1; i < 16; i++) colours[i] = 0xFF000000 | i;
        List<int[]> rects = new ArrayList<>();
        PixelCanvas canvas = new PixelCanvas() {
            public int width() { return 320; }
            public int height() { return 224; }
            public void fill(int x, int y, int w, int h, int argb) { rects.add(new int[] {x, y, w, h, argb}); }
        };
        menu.draw(canvas, "A", 10, 20, 2, colours);
        assertFalse(rects.isEmpty(), "the menu A has ink");
        for (int[] r : rects) {
            assertTrue(r[0] >= 10 && r[1] >= 20 && r[0] + r[2] <= 10 + 16 && r[1] + r[3] <= 20 + 16);
            assertNotEquals(0, r[4], "index 0 stays transparent");
        }
        assertEquals(8 * 3, menu.width("A B"), "spaces advance one cell");
        rects.clear();
        colours[1] = colours[6] = colours[7] = 0;
        menu.draw(canvas, "A", 0, 0, 1, colours);
        assertTrue(rects.isEmpty(), "alpha-0 colours are skipped");
    }

    private void assertFace(NativeLettering.Face face, int height, String chars) {
        NativeLettering lettering = NativeLettering.load(services, face);
        assertNotNull(lettering, face.name());
        assertEquals(face, lettering.face());
        assertEquals(height, lettering.height(), face.name());
        for (char c : chars.toCharArray()) assertTrue(lettering.has(c), face + " has " + c);
        assertEquals(8 * chars.length(), lettering.width(chars), face + " glyphs are one cell wide");
    }
}
