package com.openggf.game.sonic2.specialstage.look;

/**
 * One picture decoded from the player's ROM, or from a chosen character's art.
 *
 * <p>{@link #pixels} holds palette entries, top row first: {@code line * 16 + colour}, and 0
 * where the picture is see-through. Look colours up in {@link HalfpipeFrame#palette} when
 * drawing, so fades and colour cycling keep working. The pixel at
 * ({@link #originX}, {@link #originY}) sits on the sprite's position.</p>
 *
 * <p>{@link #id} never changes for the same picture, so it can key a texture cache.</p>
 */
public final class HalfpipeImage {
    public final int id;
    public final int width, height;
    public final int originX, originY;
    public final byte[] pixels;

    public HalfpipeImage(int id, int width, int height, int originX, int originY, byte[] pixels) {
        this.id = id;
        this.width = width;
        this.height = height;
        this.originX = originX;
        this.originY = originY;
        this.pixels = pixels;
    }
}
