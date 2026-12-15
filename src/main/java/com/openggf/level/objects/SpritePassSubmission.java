package com.openggf.level.objects;

/**
 * An object whose routine does not always queue it for the sprite pass
 * ({@code Draw_Sprite} / {@code DisplaySprite}). Only queued objects have
 * {@code render_flags.on_screen} written by BuildSprites / Render_Sprites
 * (sonic3k.asm:36376-36410). An unqueued object keeps the bit it last had:
 * clear if it never queued, or the stale value of its last queued pass.
 */
public interface SpritePassSubmission {

    /** Whether this pass's routine queued the object for the sprite pass. */
    boolean submitsToSpritePass();
}
