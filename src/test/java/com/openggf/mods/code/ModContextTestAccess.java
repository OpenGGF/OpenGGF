package com.openggf.mods.code;

import com.openggf.game.GameModule;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.io.ModAssetRoot;
import com.openggf.mods.scene.ModSceneFactory;

/** Lets tests outside this package drive the package-private registration transaction. */
public final class ModContextTestAccess {
    public static ModRegistrationPlan freezeWithObject(String owner, String baseGame, String name,
            com.openggf.level.objects.ObjectFactory factory) {
        ModContext context = new ModContext(owner, baseGame, ModAssetRoot.forTests(owner));
        context.registerObject(name, factory);
        return context.freeze();
    }

    /** Exercise the inherited-zone path without packaging a mod or loading its assets. */
    public static GameModule wrapZoneEvents(GameModule module) {
        var events = new ModZoneEventProvider(module.getLevelEventProvider(),
                module.getZoneRegistry().getZoneCount(), java.util.List.of(), null);
        return new DelegatingGameModule(module, "test-zone") {
            @Override public LevelEventProvider getLevelEventProvider() { return events; }
        };
    }

    private ModContextTestAccess() {
    }

    /** An open registration context over {@code assets}, for registration-time loaders such as cutscenes. */
    public static ModContext openContext(String owner, String baseGame, ModAssetRoot assets) {
        return new ModContext(owner, baseGame, assets);
    }

    public static ModRegistrationPlan freezeWithStartupScene(String owner, String baseGame, ModSceneFactory factory) {
        ModContext context = new ModContext(owner, baseGame, ModAssetRoot.forTests(owner));
        context.registerStartupScene(factory);
        return context.freeze();
    }

    /** The engine's wrapper for a registered startup scene, as {@link ModBackedGamePatch} serves it. */
    public static OwnedSceneFactory ownedScene(String owner, ModSceneFactory factory, ModFaultBoundary boundary) {
        return new OwnedSceneFactory(owner, factory, boundary);
    }

    public static ModRegistrationPlan freezeWithDisplayWidth(String owner, String baseGame, int width) {
        ModContext context = new ModContext(owner, baseGame, ModAssetRoot.forTests(owner));
        context.requireDisplayWidth(width);
        return context.freeze();
    }

    public static ModRegistrationPlan freezeWithMutator(String owner, String baseGame,
            com.openggf.mods.mutators.MutatorDefinition definition) {
        ModContext context = new ModContext(owner, baseGame, ModAssetRoot.forTests(owner));
        context.registerMutator(definition);
        return context.freeze();
    }

    public static ModRegistrationPlan freezeStandaloneWithDisplayWidth(String owner, int width) {
        ModContext context = new ModContext(owner, null, ModAssetRoot.forTests(owner), null, true);
        context.requireDisplayWidth(width);
        return context.freeze();
    }

    public static ModRegistrationPlan freezeStandaloneWithStartupScene(String owner, ModSceneFactory factory) {
        ModContext context = new ModContext(owner, null, ModAssetRoot.forTests(owner), null, true);
        context.registerStartupScene(factory);
        return context.freeze();
    }
}
