package com.openggf.game.rewind;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.NativeGameStateOps;
import com.openggf.game.BonusStageProvider;
import com.openggf.game.GameMode;
import com.openggf.game.internal.CampaignPauseControls.Continuation;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.internal.NativeStagePacingOwners;
import com.openggf.game.mutators.GameplayMutatorPacing;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.level.Level;

/** Internal running-owner history, separate from held-only BK2 and comparison/trace rows. */
record LiveRewindPacingFrame(GameplayModeContext context, WorldSession world, Level level,
                             SpecialStageProvider special, long specialEpoch,
                             BonusStageProvider bonus, long bonusEpoch,
                             GameplayMutatorPacing pacing, PlayerInputState player1, PlayerInputState player2,
                             GameplayMutatorPacing.Snapshot afterTick, Object policyHistory, boolean campaignPauseWait,
                             boolean campaignPaused, Continuation campaignContinuation) {
    static LiveRewindPacingFrame capture(GameMode mode, GameplayModeContext context,
                                         SpecialStageProvider special, InputHandler input) {
        return capture(mode, context, special, input, false);
    }

    static LiveRewindPacingFrame capture(GameMode mode, GameplayModeContext context,
                                         SpecialStageProvider special, InputHandler input, boolean campaignPauseWait) {
        if (context == null || !context.isGameplayRuntimeReady()) return null;
        var world = context.getWorldSession();
        var pacing = WorldSessionPolicyAccess.getService(world, GameplayMutatorPacing.class);
        if (pacing == null && mode != GameMode.LEVEL) return null;
        // Controllers own their pad mapping, but still share the world's policy journal.
        if (!WorldSessionPolicyAccess.hasPolicies(world) && world.getGameModule().gameplayFrameController() != null)
            return null;
        var specialOwner = NativeStagePacingOwners.special(special);
        var bonus = mode == GameMode.BONUS_STAGE ? context.getActiveBonusStageProvider() : null;
        var bonusOwner = NativeStagePacingOwners.bonus(bonus);
        if (mode == GameMode.SPECIAL_STAGE && specialOwner == null
                || mode == GameMode.BONUS_STAGE && bonusOwner == null
                || mode != GameMode.LEVEL && mode != GameMode.SPECIAL_STAGE && mode != GameMode.BONUS_STAGE)
            return null;
        var state = mode == GameMode.LEVEL ? context.getGameStateManager() : null;
        return new LiveRewindPacingFrame(context, world, context.getLevelManager().getCurrentLevel(),
                special, specialOwner == null ? 0 : specialOwner.pacingState().entryEpoch(),
                bonus, bonusOwner == null ? 0 : bonusOwner.pacingEntryEpoch(), pacing,
                input.logical().player1(), input.logical().player2(), pacing == null ? null : pacing.capture(),
                WorldSessionPolicyAccess.captureHistory(world), campaignPauseWait,
                state != null && state.isGamePaused(), state == null ? null : NativeGameStateOps.campaignPauseContinuation(state));
    }

    LogicalInputSnapshot admitted(LogicalInputSnapshot recorded, GameplayModeContext current,
                                  SpecialStageProvider provider) {
        if (!matches(current, provider)) return recorded;
        return new LogicalInputSnapshot(player1, player2, recorded.menuUp(), recorded.menuDown(),
                recorded.menuLeft(), recorded.menuRight(), recorded.menuAccept(), recorded.menuBack(),
                recorded.menuStart(), recorded.anyActionPressed(), recorded.debugModeTogglePressed(),
                recorded.debugShiftDown(), recorded.debugControlDown(), recorded.debugAltDown(), recorded.debugSuperDown());
    }

    void restoreBeforeTick(GameplayModeContext current,SpecialStageProvider provider) {
        if (!matches(current, provider)) return;
        WorldSessionPolicyAccess.restoreHistoryBefore(world, policyHistory);
        if (campaignContinuation != null && !campaignPauseWait) {
            // Admission already happened. The recorded B/C body runs with
            // the native pause flag armed, including its HUD and art gates.
            restoreCampaignPause(current);
        }
    }
    void endReplay(GameplayModeContext current) {
        if(current!=null)WorldSessionPolicyAccess.endHistoryReplay(current.getWorldSession());
    }

    void restoreAfterTick(GameplayModeContext current, SpecialStageProvider provider) {
        if (matches(current, provider)) {
            if (campaignContinuation != null) restoreCampaignPause(current);
            if (pacing != null) pacing.restore(afterTick);
            WorldSessionPolicyAccess.restoreHistoryAfter(world,policyHistory);
        }
    }

    private void restoreCampaignPause(GameplayModeContext current) {
        var state = current.getGameStateManager();
        state.setGamePaused(campaignPaused);
        NativeGameStateOps.setCampaignPauseContinuation(state, campaignContinuation);
    }

    boolean isCampaignPauseWait(GameplayModeContext current) {
        return campaignPauseWait && matches(current, null);
    }

    private boolean matches(GameplayModeContext current, SpecialStageProvider provider) {
        if (current != context || !current.isGameplayRuntimeReady() || current.getWorldSession() != world
                || current.getLevelManager().getCurrentLevel() != level || provider != special
                || WorldSessionPolicyAccess.getService(world, GameplayMutatorPacing.class) != pacing) return false;
        var specialOwner = NativeStagePacingOwners.special(provider);
        if (special != null && (specialOwner == null || specialOwner.pacingState().entryEpoch() != specialEpoch))
            return false;
        if (bonus == null) return true;
        var bonusOwner = NativeStagePacingOwners.bonus(bonus);
        return current.getActiveBonusStageProvider() == bonus && bonusOwner != null
                && bonusOwner.pacingEntryEpoch() == bonusEpoch;
    }
}
