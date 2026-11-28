package com.openggf.game.patch;

import java.util.function.Predicate;

/** Prepares a patch plan using the caller's launch-scoped owner selection. */
public final class ScopedLaunch {
    private ScopedLaunch() { }

    public static ModuleResolutionService.PreparedLaunch prepare(ModuleResolutionService resolver,
            boolean modsOn, Predicate<String> owners) {
        return resolver.prepareLaunch(modsOn ? ModuleResolutionService.LaunchPolicy.STANDARD
                : ModuleResolutionService.LaunchPolicy.DETERMINISTIC, owners);
    }
}
