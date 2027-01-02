package com.openggf.game.internal;

/**
 * Marks a controller whose native powered-form routine runs in the normal
 * player control body, after movement/display and before history/water/animation.
 * Other controllers retain their status-tail dispatch.
 */
public interface NativeSuperStateBeforeAnimation {
    void updateNativeControlBeforeAnimation();

    /** Global palette work follows the complete object pass, including hurt/death. */
    void updateNativeGlobalPaletteAfterObjects();

    /** Whether the native transformation check can pass after the HUD timer stops. */
    default boolean allowsTransformationWhileHudTimerStopped() {
        return false;
    }

    /** A guest can lose the form before its palette fade would release movement. */
    default boolean cancelTransformationOnTimerStop() {
        return false;
    }

    /** Native secondary invincibility can outlive the cleared monitor timer. */
    default boolean preserveExistingInvincibilityStars() {
        return false;
    }
}
