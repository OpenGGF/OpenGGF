package com.openggf.level.objects.mod;

import com.openggf.level.objects.TouchResponseResult;

import java.util.Objects;

/** Pre-dispatch touch contact passed to {@link ModTouchPolicy#resolve(TouchContact)}. */
@com.openggf.game.ModApi
public record TouchContact(
        TouchPlayerFacts player,
        TouchResponseResult response,
        int vIntRunCount) {
    public TouchContact {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(response, "response");
    }
}
