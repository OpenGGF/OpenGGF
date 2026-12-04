package com.openggf.control;

import com.openggf.game.GameMode;

/** The input affordances of the current picture, shared by touch routing and drawing. */
public enum TouchControlContext {
    ENGINE(false, Action.NONE, Action.NONE, false),
    TITLE(false, Action.NONE, Action.NONE, false),
    TRANSITION(false, Action.NONE, Action.NONE, false),
    CINEMATIC(false, Action.NONE, Action.PAUSE, false),
    MENU(true, Action.OK, Action.BACK, false),
    CONFIRM(false, Action.OK, Action.NONE, false),
    GAMEPLAY(true, Action.JUMP, Action.PAUSE, true),
    COMPETITION(true, Action.JUMP, Action.PAUSE, false),
    SPECIAL(true, Action.JUMP, Action.PAUSE, true),
    BONUS(true, Action.JUMP, Action.PAUSE, true),
    SKIP(false, Action.NONE, Action.SKIP, false);

    public enum Action { NONE, JUMP, OK, PAUSE, BACK, SKIP }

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

    public boolean floating() {
        return primary == Action.JUMP;
    }

    public boolean visible() {
        return primary != Action.NONE || secondary != Action.NONE;
    }

    public static TouchControlContext resolve(GameMode mode, boolean modal, boolean titleMenu, boolean demo) {
        if (modal) return ENGINE;
        if (demo) return SKIP;
        return switch (mode) {
            case LEVEL -> GAMEPLAY;
            case COMPETITION -> COMPETITION;
            case SPECIAL_STAGE -> SPECIAL;
            case BONUS_STAGE -> BONUS;
            case TITLE_CARD, SPECIAL_STAGE_RESULTS -> TRANSITION;
            case TITLE_SCREEN -> titleMenu ? MENU : TITLE;
            case DATA_SELECT, LEVEL_SELECT, OPTIONS, COMPETITION_MENU, BLUE_SPHERES -> MENU;
            case CONTINUE_SCREEN, COMPETITION_RESULTS -> CONFIRM;
            case CREDITS_TEXT, CREDITS_DEMO, TRY_AGAIN_END, ENDING_CUTSCENE -> SKIP;
            case LEGAL_DISCLAIMER, MASTER_TITLE_SCREEN, NATIVE_MOD_NOTICE, MOD_SCENE, EDITOR -> ENGINE;
        };
    }
}
