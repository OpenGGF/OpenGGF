package com.openggf.control;

/** Optional semantic input and hit targets owned by a native menu presentation. */
public interface NativeTouchMenu {
    enum Tap { IGNORED, SELECTED, CONFIRMED, CONFIRM_WITH_START }

    /** Tracks the last direct selection so a preselected row still takes two taps. */
    final class RowTap {
        private int armed = -1;

        public boolean confirms(int row, int selection) {
            boolean confirm = row == selection && row == armed;
            armed = confirm ? -1 : row;
            return confirm;
        }

        public void clear() { armed = -1; }
    }

    default boolean showsChoices() { return true; }

    /** Opt in only while the native screen is listening for controller input. */
    default TouchControlContext touchContext() {
        return showsChoices() ? TouchControlContext.MENU : TouchControlContext.TITLE;
    }

    default Tap tapChoice(int x, int y) { return Tap.IGNORED; }

    /** Returns true if the menu handled Back locally. */
    default boolean back() { return false; }
}
