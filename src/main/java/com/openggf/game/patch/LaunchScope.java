package com.openggf.game.patch;

import com.openggf.game.GameId;
import com.openggf.game.mutators.MutatorSetupPage;

import java.util.Set;
import java.util.function.Predicate;

/** Prepares a patch plan using the caller's launch-scoped owner selection. */
public final class LaunchScope {
    private LaunchScope() { }

    public static ModuleResolutionService.PreparedLaunch prepare(ModuleResolutionService resolver,
            boolean modsOn, Predicate<String> owners) {
        return resolver.prepareLaunch(modsOn ? ModuleResolutionService.LaunchPolicy.STANDARD
                : ModuleResolutionService.LaunchPolicy.DETERMINISTIC, owners);
    }

    /** Owners admitted for this game, independent of the team selected inside Data Select. */
    public static Set<String> activeModIds(ModuleResolutionService.PreparedLaunch launch,
            String game, Predicate<String> additionalOwners) {
        return ModuleResolutionService.activeModIds(launch, game, additionalOwners);
    }

    public static MutatorSetupPage.Factory stockMutators(ModuleResolutionService resolver,
            ModuleResolutionService.PreparedLaunch launch, GameId game) {
        return resolver.stockMutators(launch, game);
    }
}
