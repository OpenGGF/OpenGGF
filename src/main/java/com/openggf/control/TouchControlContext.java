package com.openggf.control;

/** The input affordances of the current picture, shared by touch routing and drawing. */
public enum TouchControlContext {
    ENGINE(false, Action.NONE, Action.NONE, false),
    TITLE(false, Action.NONE, Action.NONE, false),
    TITLE_PAD(true, Action.ABC, Action.NONE, false),
    TITLE_CHOICES(true, Action.ABC, Action.BACK, false),
    TITLE_SELECT(true, Action.OK, Action.BACK, false),
    SOUND_TEST(true, Action.ABC, Action.BACK, false),
    TRANSITION(false, Action.NONE, Action.NONE, false),
    CINEMATIC(false, Action.NONE, Action.PAUSE, false),
    MENU(true, Action.OK, Action.BACK, false),
    CREDITS(true, Action.DASH, Action.HUB_BACK, false),
    SCENE(true, Action.ABC, Action.PAUSE, false),
    CONFIRM(false, Action.OK, Action.NONE, false),
    GAMEPLAY(true, Action.JUMP, Action.PAUSE, true),
    /** Gameplay while a mod is active: mods can run Start-confirmed menus inside a level. */
    MOD_GAMEPLAY(true, Action.JUMP, Action.PAUSE, true),
    COMPETITION(true, Action.JUMP, Action.PAUSE, false),
    SPECIAL(true, Action.JUMP, Action.PAUSE, true),
    BONUS(true, Action.JUMP, Action.PAUSE, true),
    SKIP(false, Action.NONE, Action.SKIP, false);

    public enum Action { NONE, JUMP, DASH, ABC, OK, PAUSE, BACK, HUB_BACK, SKIP }

    /** Keep both floating controls above the contributor showcase and reader button. */
    public static final int CREDITS_SHOWCASE_TOP = 165;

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

    public boolean compactPad() {
        return titleControls() || this == SOUND_TEST;
    }

    public boolean floating() {
        return primary == Action.JUMP || primary == Action.DASH;
    }

    /** A small Start disc beside pause, for menus that a mod runs inside a level. */
    public boolean startButton() {
        return this == MOD_GAMEPLAY;
    }

    public boolean visible() {
        return primary != Action.NONE || secondary != Action.NONE;
    }
}
