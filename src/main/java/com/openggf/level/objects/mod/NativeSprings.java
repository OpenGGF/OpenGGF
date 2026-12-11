package com.openggf.level.objects.mod;

import com.openggf.game.GameServices;
import com.openggf.level.objects.ObjectFactory;

import java.util.Objects;

/**
 * Supported factory for donor-backed native springs with named behavioral recipes.
 * Keeps native solid-contact, art, animation, sound, and rewind recreation inside the owning game module.
 */
@com.openggf.game.ModApi
public final class NativeSprings {
    private NativeSprings() {
    }

    public static ObjectFactory factory(NativeSpringRecipe recipe) {
        Objects.requireNonNull(recipe, "recipe");
        return (spawn, registry) -> GameServices.module().createNativeSpring(
                spawn, registry.getPrimaryName(spawn.objectId()), recipe);
    }
}
