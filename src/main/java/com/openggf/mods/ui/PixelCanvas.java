package com.openggf.mods.ui;

/** Logical screen pixels, origin at the top left. Colours are {@code 0xAARRGGBB}. */
@com.openggf.game.ModApi
public interface PixelCanvas {
    int width();
    int height();
    /** Nonpositive rectangles and transparent colours have no visible effect. */
    void fill(int x, int y, int width, int height, int argb);

    /**
     * Draws text in the engine's lettering with its top-left at (x, y); {@code argb} tints it.
     * Text the outlined menu font covers (letters, digits, common punctuation) uses its 9x10
     * cells on a 10-pixel advance. Any other string is shaped as a
     * whole in the player's interface language, with the same fonts, joining, bidi and fallback
     * as the host menus (Arabic, Devanagari, Bengali, Thai, CJK, Cyrillic, accented Latin), and
     * drawn with the same one-pixel dark outline; taller scripts extend below the 10-pixel cell
     * (see {@code SceneCanvas.textHeight}). Use it as the fallback when a mod's own bitmap font
     * cannot draw a translated string. This default fills runs of pixels, so prefer
     * {@code SceneCanvas}, which draws each string as one cached image, for long text.
     */
    default void text(String text, int x, int y, int argb) {
        com.openggf.mods.scene.host.SceneText.fill(this, text, x, y, argb);
    }

    /** Width in pixels of what {@link #text} draws. */
    default int textWidth(String text) {
        return com.openggf.mods.scene.host.SceneText.width(text);
    }
}
