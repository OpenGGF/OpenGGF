package com.openggf.editor.hud;

import com.openggf.editor.hud.EditorHudLayout.Rect;

/**
 * Where the studio's canvas and preview stages are drawn, in units of {@link #scale()} whole screen
 * pixels. The HUD and a desktop window each supply one, so both show the same pictures.
 */
public interface SpriteStudioPainter {
    /** Screen pixels per unit. */
    int scale();

    /** Counts sixtieths of a second for moving outlines. */
    long tick();

    SpriteStudioPictures pictures();

    /** False while a front end only works out where things are. */
    default boolean drawing() { return true; }

    void rect(float x, float y, float w, float h, int rgb, float alpha);

    /** Draws a sub-image; row 0 of the texture is at the top. */
    void image(int texture, float x, float y, float w, float h, float u0, float vTop, float u1, float vBottom, float alpha);

    /** Limits drawing to a box inside the current one until {@link #unclip()}. */
    void clip(Rect rect);

    void unclip();

    /** A one-unit outline inside the box. */
    default void frame(Rect r, int rgb, float alpha) {
        rect(r.x(), r.y(), r.w(), 1, rgb, alpha);
        rect(r.x(), r.bottom() - 1, r.w(), 1, rgb, alpha);
        rect(r.x(), r.y() + 1, 1, r.h() - 2, rgb, alpha);
        rect(r.right() - 1, r.y() + 1, 1, r.h() - 2, rgb, alpha);
    }

    /** A box with its corners taken off. */
    default void pill(Rect r, int rgb, float alpha) {
        rect(r.x() + 1, r.y(), r.w() - 2, r.h(), rgb, alpha);
        rect(r.x(), r.y() + 1, 1, r.h() - 2, rgb, alpha);
        rect(r.right() - 1, r.y() + 1, 1, r.h() - 2, rgb, alpha);
    }

    /** The nearest whole screen pixel. */
    default float snap(float units) { return Math.round(units * scale()) / (float) scale(); }

    /** Draws a frame of a filmstrip, optionally facing left. */
    default void sprite(SpriteStudioPictures.Strip strip, int frame, float x, float y, float size, boolean mirrored, float alpha) {
        if (!drawing() || strip == null) return;
        float u0 = frame / (float) strip.frames(), u1 = (frame + 1) / (float) strip.frames();
        image(strip.texture(), snap(x), snap(y), strip.width() * size, strip.height() * size, mirrored ? u1 : u0, 0, mirrored ? u0 : u1, 1, alpha);
    }
}
