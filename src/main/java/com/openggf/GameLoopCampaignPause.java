package com.openggf;

import com.openggf.audio.AudioNativePauseAccess;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.internal.CampaignPauseControls.Continuation;
import com.openggf.game.internal.CampaignPauseControls;
import com.openggf.game.session.GameplayModeContext;

import static com.openggf.game.internal.CampaignPauseControls.Continuation.*;

/**
 * Each pause row services its own VBlank and polls the pad. A/B/C or Start
 * return to the caller before its distinct ordinary VBlank and level pass.
 * See PauseGame (_inc/PauseGame.asm:6-65), Level_MainLoop (sonic.asm:2998-3006),
 * Pause_Loop (s2.asm:1595-1632), Level_MainLoop (s2.asm:5088-5095),
 * Pause_Loop (docs/kis2disasm/s2.asm:1725-1762),
 * Pause_Loop (sonic3k.asm:1572-1625), and LevelLoop (sonic3k.asm:7916-7926).
 */
final class GameLoopCampaignPause {
    private GameLoopCampaignPause() { }

    static boolean ownsStart(GameplayModeContext context) {
        if (context == null || context.getGameStateManager() == null) return false;
        var world = context.getWorldSession();
        var rules = world == null ? null : world.getGameModule().getGameService(CampaignPauseControls.class);
        return rules != null && (rules.unlocked().getAsBoolean()
                || NativeGameStateOps.hasCampaignPauseContinuation(context.getGameStateManager()));
    }

    // Native waits occupy presentation rows even when a mutator changes ordinary gameplay speed.
    static boolean blocksPacing(GameplayModeContext context, InputHandler input) {
        if (!ownsStart(context) || input == null) return false;
        var rules = context.getWorldSession().getGameModule().getGameService(CampaignPauseControls.class);
        return NativeGameStateOps.hasCampaignPauseContinuation(context.getGameStateManager()) || rules.startPressed(input.logical());
    }

    /** The existing cartridge Start path remains in charge when the cheat is locked. */
    static boolean holds(LevelFrameContext context, boolean nativeStart, LogicalInputSnapshot input,
                         AudioNativePauseAccess.Port audio) {
        var state = context.gameStateManager();
        if (state == null) return false;
        var rules = input != null ? context.gameModule().getGameService(CampaignPauseControls.class) : null;
        if (rules == null) return state.applyPauseToggle(nativeStart);
        Continuation phase = NativeGameStateOps.campaignPauseContinuation(state);
        boolean unlocked = rules.unlocked().getAsBoolean();
        if (phase == NONE && !unlocked) return state.applyPauseToggle(nativeStart);

        if (phase == TITLE || phase == RESUME || phase == ADVANCE) {
            if (audio != null) audio.requestResume();
            // A level pass retained by B/C re-enters PauseGame at its head.
            // A retains TITLE until the ordinary pass completes its handoff.
            if (phase != TITLE) {
                NativeGameStateOps.setCampaignPauseContinuation(state, phase == ADVANCE ? ENTER : NONE);
            }
            return false;
        }

        boolean start = nativeStart || rules.startPressed(input);
        if (phase == NONE && !state.isGamePaused()) {
            // The ordinary wait polled this Start. Enter PauseGame on the
            // next row, after the current level body has completed.
            if (start && state.applyPauseToggle(true)) {
                state.setGamePaused(false);
                NativeGameStateOps.setCampaignPauseContinuation(state, ENTER);
            }
            return false;
        }
        if (!state.applyPauseToggle(phase == ENTER && !state.isGamePaused())) {
            NativeGameStateOps.setCampaignPauseContinuation(state, NONE);
            if (phase == WAIT && audio != null) audio.requestResume();
            return false;
        }

        // The driver observes the pause write on this wait's presentation.
        // Its resume write belongs to the distinct following ordinary row.
        if (phase != WAIT && audio != null) audio.requestPause();
        Continuation next = switch (CampaignPauseControls.cheat(input.player1(), unlocked)) {
            case TITLE -> TITLE;
            case ADVANCE -> ADVANCE;
            case NONE -> start ? RESUME : WAIT;
        };
        state.setGamePaused(next == WAIT || next == ADVANCE);
        NativeGameStateOps.setCampaignPauseContinuation(state, next);
        return true;
    }
}
