package com.openggf.game.internal;

/** Control-phase dispatch for powered forms with separate local presentation work. */
public interface OrdinarySuperControl {
    boolean runsBeforeAnimation();

    void updateAfterControl();
}
