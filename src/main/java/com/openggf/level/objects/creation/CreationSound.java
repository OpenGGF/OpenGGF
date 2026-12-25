package com.openggf.level.objects.creation;

/**
 * What a creator can pick for a sprite to sound like. Each name means the same in every game, and
 * {@link CreationSounds} says which effect that is there. Sprites store the position in this list,
 * so new sounds go at the end.
 */
public enum CreationSound {
    /** What the sprite sounds like when its creator picks nothing. */
    USUAL,
    NONE,
    JUMP, SPRING, BUMPER, HIT, WHOOSH, FIRE, BUBBLE, SPLASH,
    CLICK, CHIME, RING, CASH, MAGIC, POP, CRUMBLE, BOOM
}
