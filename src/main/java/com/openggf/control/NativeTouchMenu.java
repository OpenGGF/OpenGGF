package com.openggf.control;

/** Optional semantic input and hit targets owned by a native menu presentation. */
public interface NativeTouchMenu {
    enum Tap { IGNORED, SELECTED, CONFIRMED }

    default boolean showsChoices() { return true; }

    default boolean touchConfirmUsesFaceButton() { return false; }

    default Tap tapChoice(int x, int y) { return Tap.IGNORED; }

    /** Returns true if the menu handled Back locally. */
    default boolean back() { return false; }
}
