package com.openggf.control;

/** The input affordances of the current picture, shared by touch routing and drawing. */
public enum TouchControlContext {
    ENGINE(false, Action.NONE, Action.NONE, false),
    TITLE(false, Action.NONE, Action.NONE, false),
    TITLE_PAD(true, Action.ABC, Action.NONE, false),
    TITLE_CHOICES(true, Action.ABC, Action.BACK, false),
    TITLE_SELECT(true, Action.OK, Action.BACK, false),
    SOUND_TEST(true, Action.ABC, Action.BACK, false),
    LEVEL_SELECT_ABC(true, Action.ABC, Action.BACK, false),
    DEBUG_SELECT(true, Action.A, Action.BACK, false),
    DEBUG_ENTRY(false, Action.A, Action.NONE, false),
    DEBUG_GAMEPLAY(true, Action.ABC, Action.PAUSE, true),
    TRANSITION(false, Action.NONE, Action.NONE, false),
    CINEMATIC(false, Action.NONE, Action.PAUSE, false),
    MENU(true, Action.OK, Action.BACK, false),
    SCENE(true, Action.ABC, Action.PAUSE, false),
    CONFIRM(false, Action.OK, Action.NONE, false),
    GAMEPLAY(true, Action.JUMP, Action.PAUSE, true),
    /** Gameplay while a mod is active: mods can run Start-confirmed menus inside a level. */
    MOD_GAMEPLAY(true, Action.JUMP, Action.PAUSE, true),
    COMPETITION(true, Action.JUMP, Action.PAUSE, false),
    SPECIAL(true, Action.JUMP, Action.PAUSE, true),
    BONUS(true, Action.JUMP, Action.PAUSE, true),
    SKIP(false, Action.NONE, Action.SKIP, false);

    public enum Action { NONE, JUMP, A, ABC, OK, PAUSE, BACK, SKIP }

    public final boolean pad;
    public final Action primary;
    public final Action secondary;
    public final boolean rewind;

    TouchControlContext(boolean pad, Action primary, Action secondary, boolean rewind) {
        this.pad = pad;
        this.primary = primary;
        this.secondary = secondary;
        this.rewind = rewind;
    }

    public boolean titleControls() {
        return this == TITLE_PAD || this == TITLE_CHOICES || this == TITLE_SELECT;
    }

    /** Select screens with separate A and Start buttons. */
    public boolean levelSelectControls() {
        return this == DEBUG_SELECT || this == LEVEL_SELECT_ABC;
    }

    boolean carriesAFrom(TouchControlContext previous) {
        // Only the unlocked level menu shares its hold with the Sound Test row.
        if (this == SOUND_TEST || previous == SOUND_TEST) {
            return this == DEBUG_SELECT || previous == DEBUG_SELECT;
        }
        return (levelSelectControls() || this == DEBUG_ENTRY)
                && (previous.titleControls() || previous.levelSelectControls() || previous == DEBUG_ENTRY);
    }

    public boolean compactPad() {
        return titleControls() || this == SOUND_TEST || levelSelectControls();
    }

    public boolean floating() {
        return primary == Action.JUMP;
    }

    /** A separate Start disc beside Pause or Back. */
    public boolean startButton() {
        return this == MOD_GAMEPLAY || this == DEBUG_SELECT;
    }

    public boolean visible() {
        return primary != Action.NONE || secondary != Action.NONE;
    }
}
