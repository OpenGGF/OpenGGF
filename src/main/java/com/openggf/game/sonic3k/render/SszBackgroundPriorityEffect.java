package com.openggf.game.sonic3k.render;

import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.sonic3k.runtime.SszZoneRuntimeState;

/**
 * Plane B's high tiles cover low Plane A and low sprites. This puts the
 * launch tower in front of the Death Egg and the act 2 island above its sky.
 */
public final class SszBackgroundPriorityEffect implements SpecialRenderEffect {
    private final boolean mask;

    public SszBackgroundPriorityEffect(boolean mask) {
        this.mask = mask;
    }

    @Override
    public SpecialRenderEffectStage stage() {
        return mask ? SpecialRenderEffectStage.SPRITE_PRIORITY_MASK
                : SpecialRenderEffectStage.AFTER_FOREGROUND;
    }

    @Override
    public void render(SpecialRenderEffectContext context) {
        if (!(GameServices.zoneRuntimeState() instanceof SszZoneRuntimeState state)) return;
        boolean tower = state.actIndex() == 0;
        if (tower && !state.usesPersistentBackgroundVdpPlane()) return;
        HczBgHighPriorityTileRenderer.render(context, tower, mask);
    }
}
