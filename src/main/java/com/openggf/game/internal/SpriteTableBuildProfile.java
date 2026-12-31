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
        // Scattered rings ask for priority several times per picture. The final base()
        // links need no caller stack or visited set. Bound the shortcut so the full
        // resolver still handles unusual depth, cycles, proxies and foreign roots.
        GameModule base = module;
        for (int depth = 0; depth < 16 && base instanceof DelegatingGameModule patch; depth++) {
            base = patch.base();
        }
        if (base instanceof SpriteTableBuildProfile profile
                && !(base instanceof DelegatingGameModule)
                && !Proxy.isProxyClass(base.getClass())
                && base.getClass().getClassLoader() == GameModule.class.getClassLoader()) {
            return profile;
        }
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
