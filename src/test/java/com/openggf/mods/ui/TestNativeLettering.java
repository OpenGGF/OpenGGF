package com.openggf.mods.ui;

import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.titlecard.TitleCardMappings;
import com.openggf.level.Pattern;
import com.openggf.util.PatternDecompressor;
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

    /**
     * The word drawn through NativeLettering matches the stock EHZ title card pixel for pixel:
     * the card's pieces (TitleCardMappings, from MapUnc_TitleCards) over the VRAM that
     * LoadTitleCard builds (s2.asm:29207-29249), with earlier pieces on top.
     */
    @Test
    void titleCardWordMatchesTheNativeEmeraldHillCard() throws Exception {
        Rom rom = services.rom();
        Pattern[] base = PatternDecompressor.nemesis(rom, Sonic2Constants.ART_NEM_TITLE_CARD_ADDR);
        Pattern[] letters = PatternDecompressor.nemesis(rom, Sonic2Constants.ART_NEM_TITLE_CARD2_ADDR);
        // TitleCardLetters_EHZ copies each new letter except E, N, O and Z to ArtTile_LevelName ($5DE).
        int[] offsets = {0, 4, 8, 12, -1, 16, 20, 24, 28, 30, 34, 38, 42, -1, -1, 48, 52, 56, 60, 64, 68, 72, 76, 82, 86, -1};
        Pattern[] vram = new Pattern[0x700 - 0x580];
        System.arraycopy(base, 0, vram, 0, Math.min(base.length, vram.length));
        int dest = 0x5DE - 0x580;
        boolean[] used = new boolean[26];
        for (char c : "EMERALD HILL".toCharArray()) {
            if (c == ' ' || offsets[c - 'A'] < 0 || used[c - 'A']) continue;
            used[c - 'A'] = true;
            int size = c == 'I' ? 2 : c == 'M' || c == 'W' ? 6 : 4;
            for (int i = 0; i < size; i++) vram[dest++] = letters[offsets[c - 'A'] + i];
        }
        TitleCardMappings.SpritePiece[] pieces = TitleCardMappings.getFrame(TitleCardMappings.FRAME_EHZ);
        int origin = pieces[0].xOffset();
        int[][] nativePixels = new int[16][200];
        for (int p = pieces.length - 1; p >= 0; p--) {
            var piece = pieces[p];
            for (int col = 0; col < piece.widthTiles(); col++) for (int row = 0; row < piece.heightTiles(); row++) {
                Pattern tile = vram[piece.tileIndex() - 0x580 + col * piece.heightTiles() + row];
                for (int py = 0; py < 8; py++) for (int px = 0; px < 8; px++) {
                    int index = tile.getPixel(px, py) & 0xF;
                    if (index != 0) nativePixels[row * 8 + py][piece.xOffset() - origin + col * 8 + px] = index;
                }
            }
        }

        int[][] drawn = new int[16][200];
        int[] colours = new int[16];
        for (int i = 1; i < 16; i++) colours[i] = 0xFF000000 | i;
        NativeLettering card = NativeLettering.load(services, NativeLettering.Face.TITLE_CARD);
        assertNotNull(card);
        card.draw(new PixelCanvas() {
            public int width() { return 200; }
            public int height() { return 16; }
            public void fill(int x, int y, int w, int h, int argb) {
                for (int py = y; py < y + h; py++) for (int px = x; px < x + w; px++) drawn[py][px] = argb & 0xF;
            }
        }, "EMERALD HILL", 0, 0, 1, colours);

        var last = pieces[pieces.length - 1];
        assertEquals(last.xOffset() - origin + last.widthTiles() * 8, card.width("EMERALD HILL"), "native word width");
        for (int y = 0; y < 16; y++) assertArrayEquals(nativePixels[y], drawn[y], "row " + y);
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
