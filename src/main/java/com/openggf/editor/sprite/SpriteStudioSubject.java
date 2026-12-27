package com.openggf.editor.sprite;

import com.openggf.level.objects.creation.CreationLibrary;

/**
 * What the Sprite Studio has open: the project's own sprites, or another look for something the game
 * already has. Every front end asks {@link SpriteStudioWorkspace#subject} and shows the same screen for both.
 */
public interface SpriteStudioSubject {
    /** The heading over its pictures, such as "Your sprites" or "Sonic". */
    String title();

    /**
     * Whether only pixels and colours are the creator's to change. What a look does, its frames, their
     * timing and size and its touch area stay the game's own, so those pages do not apply.
     */
    default boolean look() { return false; }

    /** The pictures to edit, as the project has them now. */
    CreationLibrary library();

    /**
     * Takes one finished edit.
     *
     * @throws IllegalArgumentException when it does not fit; the studio then keeps the picture as it was
     */
    void publish(CreationLibrary edited);
}
