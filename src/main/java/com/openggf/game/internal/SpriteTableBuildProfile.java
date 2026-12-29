package com.openggf.game.internal;

import com.openggf.game.GameModule;
import com.openggf.game.patch.DelegatingGameModule;

import java.lang.reflect.Proxy;

/** Native sprite-table producer order; independent of game names and presentation width. */
public interface SpriteTableBuildProfile {
    static SpriteTableBuildProfile forModule(GameModule module) {
        if (module instanceof SpriteTableBuildProfile profile) return profile;
        if (module == null) return null;
        var service = module.getGameService(SpriteTableBuildProfile.class);
        if (service != null) return service;
        // A scattered ring asks for priority several times per picture. For one patch
        // over a native module, the final base() already gives us the lineage root.
        // Avoid building a caller stack and a visited set for every one of those reads.
        if (module instanceof DelegatingGameModule patch) {
            var base = patch.base();
            if (base instanceof SpriteTableBuildProfile profile
                    && !(base instanceof DelegatingGameModule)
                    && !Proxy.isProxyClass(base.getClass())
                    && base.getClass().getClassLoader() == GameModule.class.getClassLoader()) {
                return profile;
            }
        }
        // Leave nested patches, projections and foreign implementations to the full resolver.
        return NativeGameModuleLineage.root(module) instanceof SpriteTableBuildProfile profile ? profile : null;
    }

    enum PlacedRings {
        OBJECT_SLOTS,
        OBJECT_SLOTS_WITH_LAYOUT_MARGINS,
        BEFORE_OBJECT_BUCKETS
    }
    enum PlacedRingY { OBJECT_MAPPING, MASK_11_BEFORE_BIAS, BIAS_BEFORE_SCREEN_WRAP }
    PlacedRings placedRingEmission();
    default PlacedRingY placedRingY() { return PlacedRingY.OBJECT_MAPPING; }
    /** Direct presentation also shows the timer update that publishes the prepared sprites. */
    default boolean projectsHudTimerAtPublication() { return false; }

    default boolean lostRingHighPriority() { return true; }
}
