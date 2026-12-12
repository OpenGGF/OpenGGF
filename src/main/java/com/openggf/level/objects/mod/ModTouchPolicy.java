package com.openggf.level.objects.mod;

/**
 * Supported pre-dispatch touch policy for creator-authored objects.
 *
 * <p>{@link #resolve(TouchContact)} executes before native hurt/attack/special dispatch.
 * Returning {@link TouchResolution#nativeDispatch()} preserves ordinary native attack,
 * bounce, and hurt behavior; returning {@link TouchResolution#replaceHit} or
 * {@link TouchResolution#pickup} applies validated state changes atomically and skips
 * native hurt dispatch. {@link #resolved(TouchOutcome)} runs immediately after the
 * decision is committed so the object can play audio, spawn drops, or update mod state.
 */
@com.openggf.game.ModApi
public interface ModTouchPolicy {
    TouchResolution resolve(TouchContact contact);

    default void resolved(TouchOutcome outcome) {
    }
}
