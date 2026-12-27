package com.openggf.game.modzone;

import com.openggf.game.ModApi;

import java.util.Objects;

/** Host-selected runtime features for one additive zone. */
@ModApi
public record ModZoneRuntimeProfile(
        ScrollPolicy scroll,
        boolean animatedTiles,
        boolean plcLoads,
        boolean specialRenderEffects,
        boolean advancedRenderModes) {

    public ModZoneRuntimeProfile {
        Objects.requireNonNull(scroll, "scroll");
    }

    public static ModZoneRuntimeProfile flatEmpty() {
        return new ModZoneRuntimeProfile(ScrollPolicy.FLAT, false, false, false, false);
    }

    /** The empty profile, with the moving tiles and colours of the stage the level was made from where it asks for them. */
    public static ModZoneRuntimeProfile flat(ModLevelSettings settings) {
        return new ModZoneRuntimeProfile(ScrollPolicy.FLAT, settings.source() != null && settings.source().movingTiles(), false, false, false);
    }

    @ModApi
    public enum ScrollPolicy {
        FLAT
    }
}
