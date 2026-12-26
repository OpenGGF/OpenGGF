// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.ui;

import willitrun.Doom;
import willitrun.core.Screen;

/** Drawing help shared by every screen: pictures by name and the small red font (hu_font). */
final class Paint {
    /** '!' to '_', the characters the font has. */
    private static final int FIRST = '!', COUNT = 63;
    private final Doom doom;
    private final int[] font = new int[COUNT];

    Paint(Doom doom) {
        this.doom = doom;
        for (int i = 0; i < COUNT; i++) font[i] = doom.wad.num("STCFN0" + (FIRST + i));
    }

    /** V_DrawPatch by name; a WAD without the picture shows nothing. */
    void picture(Screen to, int x, int y, String name) {
        int lump = doom.wad.check(name);
        if (lump >= 0) doom.video.patch(to, x, y, lump);
    }

    /** A 320x200 picture in the middle of a black screen. */
    void page(Screen to, String name) {
        clear(to);
        picture(to, to.left(), to.top(), name);
    }

    void clear(Screen to) { doom.video.fill(to, 0, 0, to.width, to.height, 0); }

    int fontHeight() { return doom.video.patchHeight(font[0]); }

    /** M_StringWidth: every character counts, line breaks included, as in the original. */
    int width(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            int glyph = glyph(text.charAt(i));
            width += glyph < 0 ? 4 : doom.video.patchWidth(glyph);
        }
        return width;
    }

    void text(Screen to, int x, int y, String text) { text(to, x, y, text, text.length(), 12, to.width); }

    /**
     * M_WriteText, HUlib_drawTextLine and F_TextWrite: the first {@code length} characters, new lines {@code step}
     * pixels apart. All stop for good at the first letter that would cross {@code right}.
     */
    void text(Screen to, int x, int y, String text, int length, int step, int right) {
        int cx = x, cy = y;
        for (int i = 0; i < Math.min(length, text.length()); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                cx = x;
                cy += step;
                continue;
            }
            int glyph = glyph(c);
            if (glyph < 0) {
                cx += 4;
                continue;
            }
            int width = doom.video.patchWidth(glyph);
            if (cx + width > right) return;
            doom.video.patch(to, cx, cy, glyph);
            cx += width;
        }
    }

    static boolean hasGlyph(char c) {
        c = upper(c);
        return c >= FIRST && c < FIRST + COUNT;
    }

    static char upper(char c) { return c >= 'a' && c <= 'z' ? (char) (c - 32) : c; }

    private int glyph(char c) { return hasGlyph(c) ? font[upper(c) - FIRST] : -1; }
}
