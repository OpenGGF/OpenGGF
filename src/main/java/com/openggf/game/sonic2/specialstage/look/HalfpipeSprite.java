package com.openggf.game.sonic2.specialstage.look;

/**
 * A sprite exactly as the ROM shows it this update: a picture and its place on the original
 * 256×224 screen. Flips are already applied to the picture.
 */
public final class HalfpipeSprite {
    public enum Role {
        SONIC, TAILS, TAILS_TAILS, RING, SPARKLE, BOMB, EXPLOSION, EMERALD, SHADOW,
        /** The two name plates and ring labels along the top. */
        HUD,
        /** Ring counts, and digits inside messages. */
        NUMBER,
        /** The checkered START banner, whole and then in pieces. */
        BANNER,
        /** Letters of GET, RINGS, TO GO, COOL and so on. */
        LETTER,
        /** The checkpoint's rainbow of rings, its hand and its wings. */
        RAINBOW, HAND, WINGS
    }

    /** Same value while the same object lives, so motion can be followed from one update to the next. */
    public final long id;
    public final Role role;
    public final HalfpipeImage image;
    /** Position on the 256×224 screen; the display clock slides it between updates. */
    public final float x, y;
    /** The ROM's picture number for this sprite. */
    public final int picture;
    /** The character a {@link Role#LETTER} or {@link Role#NUMBER} shows, or 0. */
    public final char letter;
    /** Drawing order: the ROM draws lower values in front. */
    public final int order;
    /** Which way the ROM turned the picture over, for looks that draw something of their own instead. */
    public final boolean flippedX, flippedY;

    public HalfpipeSprite(long id, Role role, HalfpipeImage image, float x, float y, int picture, char letter, int order) {
        this(id, role, image, x, y, picture, letter, order, false, false);
    }

    public HalfpipeSprite(long id, Role role, HalfpipeImage image, float x, float y, int picture, char letter, int order,
                          boolean flippedX, boolean flippedY) {
        this.id = id;
        this.role = role;
        this.image = image;
        this.x = x;
        this.y = y;
        this.picture = picture;
        this.letter = letter;
        this.order = order;
        this.flippedX = flippedX;
        this.flippedY = flippedY;
    }

    HalfpipeSprite movedTo(float newX, float newY) {
        return newX == x && newY == y ? this
                : new HalfpipeSprite(id, role, image, newX, newY, picture, letter, order, flippedX, flippedY);
    }
}
