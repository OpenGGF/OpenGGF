package com.openggf.level.objects.mod;

import java.util.Objects;

/** Recipe describing a donor-backed native spring variation for {@link NativeSprings}. */
@com.openggf.game.ModApi
public record NativeSpringRecipe(SpringSideEntry sideEntry) {
    public NativeSpringRecipe {
        Objects.requireNonNull(sideEntry, "sideEntry");
    }

    public static NativeSpringRecipe up(SpringSideEntry sideEntry) {
        return new NativeSpringRecipe(sideEntry);
    }
}
