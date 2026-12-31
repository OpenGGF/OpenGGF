package com.openggf.level.render;

/** Engine-only drawing with a level's scoped palette bank. The bank expires with its graphics context. */
public final class PatternSpriteRendererInternalAccess {
    private PatternSpriteRendererInternalAccess() { }

    public static void drawScaledFrame(PatternSpriteRenderer renderer, int frame, int x, int y,
                                       boolean hFlip, boolean vFlip, float scale, int paletteBase) {
        renderer.drawScaledFrame(frame, x, y, hFlip, vFlip, scale, paletteBase);
    }
}
