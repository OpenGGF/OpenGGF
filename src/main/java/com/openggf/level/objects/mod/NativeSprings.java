package com.openggf.level.objects.mod;

import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectFactory;
import com.openggf.level.objects.ObjectServices;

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
        return (spawn, registry) -> {
            ObjectServices services = ObjectConstructionContext.current();
            if (services == null) {
                throw new IllegalStateException("NativeSprings.factory requires an active ObjectConstructionContext");
            }
            return services.gameModule().createNativeSpring(
                    spawn, registry.getPrimaryName(spawn.objectId()), recipe);
        };
    }
}
