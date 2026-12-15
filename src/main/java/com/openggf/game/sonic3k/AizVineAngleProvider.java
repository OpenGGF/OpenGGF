package com.openggf.game.sonic3k;

/**
 * Runtime owner view of ROM {@code AIZ_vine_angle}.
 */
public interface AizVineAngleProvider {
    int aizVineAngleWord();

    /** Sets the word; a standalone trace entry seeds the session's derived value. */
    void restoreAizVineAngleWord(int word);
}
