package com.openggf.game.internal;

/** Control-phase dispatch for powered forms with separate local presentation work. */
public interface OrdinarySuperControl {
    boolean runsBeforeAnimation();

    /** Publish transformation control before the player's local animation and touch. */
    default boolean usesPlayerSlotTransformationLock() {
        return false;
    }

    /** One fade step when the normal level palette phase is held. */
    boolean advanceTransformationPalette();

    void updateAfterControl();
}
