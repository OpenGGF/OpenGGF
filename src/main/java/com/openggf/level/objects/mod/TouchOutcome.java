package com.openggf.level.objects.mod;

import java.util.Objects;

/** Post-resolution touch outcome delivered to {@link ModTouchPolicy#resolved(TouchOutcome)}. */
@com.openggf.game.ModApi
public record TouchOutcome(
        TouchContact contact,
        TouchEffect effect,
        TouchPlayerFacts playerAfter,
        boolean objectConsumed) {
    public TouchOutcome {
        Objects.requireNonNull(contact, "contact");
        Objects.requireNonNull(effect, "effect");
        Objects.requireNonNull(playerAfter, "playerAfter");
    }
}
