package com.openggf.game.internal;

/** Engine-only policy for control and animation when an active Super form ends. */
public interface NativeSuperReversionPolicy {
    boolean preservesActiveObjectControl();

    default boolean preservesCurrentAnimation() {
        return false;
    }
}
