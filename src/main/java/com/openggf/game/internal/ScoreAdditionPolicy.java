package com.openggf.game.internal;

import com.openggf.game.GameStateManager;

/** Internal score-counter rules supplied by the loaded game. */
@FunctionalInterface
public interface ScoreAdditionPolicy {
    // AddPoints stores units of ten; the HUD adds the final zero in both retail games:
    // S1 AddPoints (sub AddPoints.asm:18-58), S2 AddPoints (s2.asm:87804-87813).
    int RETAIL_MAXIMUM = 9_999_990;
    ScoreAdditionPolicy RETAIL_CAPPED = () -> RETAIL_MAXIMUM;

    int maximumScore();

    /**
     * The score just reached {@code score} (after the cap). A game whose {@code AddPoints} awards a life at a
     * score threshold does it here; the default awards none.
     */
    default void scoreAdded(GameStateManager state, int score) { }

    default boolean resetsLifeThresholdOnContinue() { return false; }
}
