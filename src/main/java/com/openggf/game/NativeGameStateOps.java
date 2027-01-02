package com.openggf.game;

import com.openggf.game.internal.CampaignPauseControls.Continuation;
import com.openggf.game.rewind.RewindRegistry;

/** Engine-internal native state writes; this bridge is outside the Mod API surface. */
public final class NativeGameStateOps {
    private NativeGameStateOps() { }

    public static boolean hasCampaignPauseContinuation(GameStateManager state) {
        return state.hasCampaignPauseContinuation();
    }

    public static Continuation campaignPauseContinuation(GameStateManager state) {
        return state.campaignPauseContinuation();
    }

    public static void setCampaignPauseContinuation(GameStateManager state, Continuation next) {
        state.setCampaignPauseContinuation(next);
    }

    /** Clear the existing captured collection word without changing other session state. */
    public static void clearSpecialRingCollection(GameStateManager state) {
        state.clearSpecialRingCollection();
    }
    public static int specialRingCollection(GameStateManager state) {
        return state.specialRingCollection();
    }

    /** Transfers a completed native tally's stored score. */
    public static void restoreScore(GameStateManager state, int score) {
        state.restoreScore(score);
    }

    /** {@code Life_count} carried into a standalone trace segment. */
    public static void restoreLives(GameStateManager state, int lives) {
        state.restoreLives(lives);
    }

    public static boolean advanceScoreLifeThreshold(GameStateManager state, int score) {
        return state.advanceScoreLifeThreshold(score);
    }

    public static int scoreLifeThreshold(GameStateManager state) {
        return state.scoreLifeThreshold();
    }

    public static void restoreScoreLifeThreshold(GameStateManager state, int threshold) {
        state.restoreScoreLifeThreshold(threshold);
    }

    public static void registerScoreLifeRewind(RewindRegistry registry, GameStateManager state) {
        registry.register(state.scoreLifeRewindAdapter());
    }

    public static void registerActCompletionSignalRewind(RewindRegistry registry, GameStateManager state) {
        registry.register(state.actCompletionSignalRewindAdapter());
    }

    public static void registerBossFightWonRewind(RewindRegistry registry, GameStateManager state) {
        registry.register(state.bossFightWonRewindAdapter());
    }

    /** True from the arena until the boss is beaten; the native boss ID can outlive the fight. */
    public static boolean isBossFightUndecided(GameStateManager state) {
        return state.isBossFightUndecided();
    }

    /** Call after the defeat confirmation when it opens another fight, or the game's ending. */
    public static void continueBossFight(GameStateManager state) {
        state.continueBossFight();
    }

    /** Native awards increment the unsigned lives byte. */
    public static void awardByteLife(GameStateManager state) {
        state.restoreLives((state.getLives() + 1) & 0xFF);
    }

    /** Writes the native Continue_count byte without changing other progress. */
    public static void restoreContinues(GameStateManager state, int value) {
        state.restoreContinues(value);
    }

    public static void capContinues(GameStateManager state, int maximum) {
        state.capContinues(maximum);
    }

    /** Writes the native emerald count independently of per-stage collection flags. */
    public static void restoreEmeraldCount(GameStateManager state, int value) {
        state.restoreEmeraldCount(value);
    }

    public static void restoreSpecialStageSaveProgress(GameStateManager state, int rings, int stageIndex) {
        state.restoreSpecialStageSaveProgress(rings, stageIndex);
    }
}
