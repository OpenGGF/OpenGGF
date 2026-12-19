package com.openggf.mods.ui;

import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kHudStaticArtFactory;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.host.SceneRomArtFactory;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.util.PatternDecompressor;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Sonic 3 &amp; Knuckles' ROM lettering reaches mod scenes through the scene host's ROM art
 * ({@code SceneRomArtFactory.forModule}, the path a scene's {@code ctx.art().rom()} takes),
 * in the shape each face promises.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kNativeLettering {
    private final Sonic3kGameModule module = new Sonic3kGameModule();

    private Rom rom() throws Exception {
        return GameServices.rom().getRom();
    }

    private NativeLettering load(NativeLettering.Face face) throws Exception {
        SceneRomArt art = SceneRomArtFactory.forModule(module, rom());
        return NativeLettering.load(art, face);
    }

    @Test
    void everyFaceDecodesThroughTheSceneRomArt() throws Exception {
        assertFace(NativeLettering.Face.MENU, 8, "0123456789*@:.ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertFace(NativeLettering.Face.HUD_DIGITS, 16, "0123456789:");
        assertFace(NativeLettering.Face.HUD_LABELS, 16, "SCORINGTME");
        NativeLettering title = load(NativeLettering.Face.TITLE_CARD);
        assertNotNull(title);
        assertEquals(24, title.height(), "two tiles of letter over the card's shadow band");
        for (char c : "ABCDEFGHIKLMNOPRSTUVYZ".toCharArray()) assertTrue(title.has(c), "title card has " + c);
        for (char c : "JQWX".toCharArray()) assertFalse(title.has(c), "no act card carries " + c);
        // TC_AIZ: L (one tile) ends at 40 and ISLAND starts at 48, so words sit one cell apart.
        assertEquals(title.width("L") + 8 + title.width("I"), title.width("L I"));
    }

    @Test
    void ringsLabelMatchesTheStockHudMapping() throws Exception {
        Pattern[] bank = PatternDecompressor.nemesis(rom(), Sonic3kConstants.ART_NEM_RING_HUD_TEXT_ADDR);
        // The live HUD's text bank: the RingHUDText letters after its 14 ring tiles.
        Pattern[] text = Arrays.copyOfRange(bank, 14, bank.length);
        var art = Sonic3kHudStaticArtFactory.create(text, new Pattern[] {new Pattern()});
        int[][] stock = new int[16][40];
        for (SpriteMappingPiece piece : art.ringsFrame().pieces()) {
            for (int row = 0; row < piece.heightTiles(); row++) {
                Pattern tile = text[piece.tileIndex() + row];
                for (int py = 0; py < 8; py++) for (int px = 0; px < 8; px++) {
                    stock[row * 8 + py][piece.xOffset() + px] = tile.getPixel(px, py) & 0xF;
                }
            }
        }
        int[][] drawn = new int[16][40];
        int[] colours = new int[16];
        for (int i = 1; i < 16; i++) colours[i] = 0xFF000000 | i;
        NativeLettering labels = load(NativeLettering.Face.HUD_LABELS);
        assertNotNull(labels);
        labels.draw(new PixelCanvas() {
            public int width() { return 40; }
            public int height() { return 16; }
            public void fill(int x, int y, int w, int h, int argb) {
                for (int py = y; py < y + h; py++) for (int px = x; px < x + w; px++) drawn[py][px] = argb & 0xF;
            }
        }, "RINGS", 0, 0, 1, colours);
        for (int y = 0; y < 16; y++) assertArrayEquals(stock[y], drawn[y], "row " + y);
    }

    @Test
    void romArtWithoutAGameModuleHasNoLettering() throws Exception {
        SceneRomArt plain = SceneRomArtFactory.create(rom(), module.getGameId(), () -> null, null);
        assertNull(NativeLettering.load(plain, NativeLettering.Face.MENU));
    }

    private void assertFace(NativeLettering.Face face, int height, String chars) throws Exception {
        NativeLettering lettering = load(face);
        assertNotNull(lettering, face.name());
        assertEquals(face, lettering.face());
        assertEquals(height, lettering.height(), face.name());
        for (char c : chars.toCharArray()) assertTrue(lettering.has(c), face + " has " + c);
        assertEquals(8 * chars.length(), lettering.width(chars), face + " glyphs are one cell wide");
    }
}
