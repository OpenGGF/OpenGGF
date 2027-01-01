package com.openggf.game;

import com.openggf.control.NativeTouchMenu;
import com.openggf.control.TouchControlContext;

import static com.openggf.control.TouchControlContext.*;

/** Maps the engine's semantic game modes to touch presentations. */
public final class TouchControlContexts {
    private TouchControlContexts() {}

    /** Menus and cinematics keep their own controls. Only a playable level needs the extra actions. */
    public static TouchControlContext withSixButtons(TouchControlContext context, boolean enabled) {
        return enabled && context == GAMEPLAY ? SIX_BUTTON_GAMEPLAY : context;
    }

    public static TouchControlContext resolve(GameMode mode, boolean modal, NativeTouchMenu menu, boolean demo) {
        if (modal) return ENGINE;
        if (demo) return SKIP;
        return switch (mode) {
            case LEVEL -> GAMEPLAY;
            case COMPETITION -> COMPETITION;
            case SPECIAL_STAGE -> SPECIAL;
            case BONUS_STAGE -> BONUS;
            case TITLE_CARD, SPECIAL_STAGE_RESULTS -> TRANSITION;
            case TITLE_SCREEN -> menu == null ? TITLE : menu.touchContext();
            case OPTIONS, LEVEL_SELECT -> menu == null ? MENU : menu.touchContext();
            case DATA_SELECT, COMPETITION_MENU, BLUE_SPHERES -> MENU;
            case CONTINUE_SCREEN, COMPETITION_RESULTS -> CONFIRM;
            case CREDITS_TEXT, CREDITS_DEMO, TRY_AGAIN_END, ENDING_CUTSCENE -> SKIP;
            case MOD_SCENE -> SCENE;
            case LEGAL_DISCLAIMER, MASTER_TITLE_SCREEN, NATIVE_MOD_NOTICE, EDITOR -> ENGINE;
        };
    }
}
