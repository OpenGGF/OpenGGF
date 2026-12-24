// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import willitrun.Doom;
import willitrun.core.Screen;

/** Pictures and textures made of known characters, read back as characters. */
class PicturesTest {
    private static final byte[] FLAT = new byte[4096];

    private static TinyWad wad() {
        return new TinyWad().lump("F_START", new byte[0]).lump("F_SKY1", FLAT).lump("STONE", FLAT).lump("F_END", new byte[0]);
    }

    private static String rows(Screen s) {
        StringBuilder out = new StringBuilder();
        for (int y = 0; y < s.height; y++)
            out.append(new String(s.pixels, y * s.width, s.width, StandardCharsets.US_ASCII).replace('\0', '.')).append('/');
        return out.toString();
    }

    @Test void patchesHonourOffsetsHolesAndFlipping() {
        Doom doom = wad().lump("PIC", TinyWad.picture(1, 1, "ab ", "c d", " ef")).texture("NONE", 8, 8).start();
        int pic = doom.wad.num("PIC");
        Screen to = new Screen(5, 4);
        doom.video.patch(to, 2, 1, pic);
        assertEquals(".ab../.c.d./..ef./...../", rows(to));
        to = new Screen(5, 4);
        doom.video.patchFlipped(to, 2, 1, pic);
        assertEquals("..ba./.d.c./.fe../...../", rows(to));
    }

    @Test void drawingIsClippedOnEverySide() {
        Doom doom = wad().lump("PIC", TinyWad.picture(0, 0, "abc", "def", "ghi")).texture("NONE", 8, 8).start();
        int pic = doom.wad.num("PIC");
        Screen to = new Screen(4, 4);
        doom.video.patch(to, -1, -1, pic);
        doom.video.patch(to, 3, 3, pic);
        doom.video.patch(to, 90, -90, pic);
        assertEquals("ef../hi../..../...a/", rows(to));
        doom.video.fill(to, 2, -5, 99, 7, 'x');
        doom.video.fill(to, 9, 0, 3, 3, 'y');
        assertEquals("efxx/hixx/..../...a/", rows(to));
    }

    @Test void coloursDropTheTwoBitsTheVgaCardDid() {
        Doom doom = wad().texture("NONE", 8, 8).start();
        int[] page = doom.video.argb(1, 0);
        int grey = doom.tables.gamma[0][200] & 0xfc;
        assertEquals(0xff000000 | grey << 16 | grey << 8 | grey, page[200]);
        assertSame(page, doom.video.argb(1, 0));
    }

    @Test void texturesJoinPatchesAndTheFirstNameWins() {
        Doom doom = wad().lump("P1", TinyWad.picture(0, 0, "ab", "cd")).lump("P2", TinyWad.picture(0, 0, "x", " ", "y"))
                .texture("NONE", 8, 8).texture("WALL", 2, 4, "P1", 0, 0, "P2", 1, 1).texture("wall", 2, 4, "P1", 0, 0).start();
        Textures t = (Textures) doom.materials;
        assertEquals(0, t.texture("-"));
        assertEquals(1, t.texture("Wall"));
        assertEquals(-1, t.checkTexture("OTHER"));
        assertThrows(IllegalArgumentException.class, () -> t.texture("OTHER"));
        assertEquals(4 << 16, t.textureHeight(1));
        assertEquals(1, t.flat("STONE"));
        assertEquals(0, t.skyFlat());

        byte[] walls = t.walls(1);
        assertEquals("ac", new String(walls, 0, 2, StandardCharsets.US_ASCII));
        assertEquals("bx\0y", new String(walls, Textures.COLUMN, 4, StandardCharsets.US_ASCII));
        // The second column is see-through at row 2, so it is stored as two posts.
        byte[] posts = t.posts(1, 1);
        assertEquals("[0, 2, 0, 98, 120, 0, 3, 1, 0, 121, 0, -1]",
                java.util.Arrays.toString(java.util.Arrays.copyOfRange(posts, t.postsAt(1, 1), 12)));
    }
}
