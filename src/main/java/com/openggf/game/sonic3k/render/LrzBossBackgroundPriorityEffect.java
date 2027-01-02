package com.openggf.game.sonic3k.render;

import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.game.sonic3k.Sonic3kZoneFeatureProvider;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelSpritePresentation;

/**
 * LRZ3's sloping pool uses high-priority Plane B tiles over Plane A's lava wall.
 * The VDP orders those tiles automatically. The engine draws its background
 * first, so replay the ROM high tiles above foreground-low and into the shared
 * low-sprite mask. The shared renderer applies sub_59DBC's column scroll too;
 * changing tile priority or drawing a new lava sprite would lose ROM ordering.
 */
public final class LrzBossBackgroundPriorityEffect implements SpecialRenderEffect {
    private static final int POOL_PERIOD = 128;
    /** Obj_59FC4 (sonic3k.asm:119897-119904) floats the lava up to here, where the corridor's ground begins. */
    private static final int POOL_END = 0xD00;
    private final boolean mask;

    public LrzBossBackgroundPriorityEffect(boolean mask) {
        this.mask = mask;
    }

    @Override public SpecialRenderEffectStage stage() {
        return mask ? SpecialRenderEffectStage.SPRITE_PRIORITY_MASK
                : SpecialRenderEffectStage.AFTER_FOREGROUND;
    }

    @Override public void render(SpecialRenderEffectContext context) {
        var level = context.levelManager();
        var displayed = LevelSpritePresentation.backgroundScrollForDraw(level);
        if (displayed == null || !LevelFrameRuntimeAccess.onRunwayStrip(level)) {
            HczBgHighPriorityTileRenderer.render(context, false, mask, displayed);
            return;
        }
        // The pool stands still against the lava wall, and ends with its room. It has no claim on
        // the replacement ground or runner, and the plane behind them shows the mountains again.
        int[] words = displayed.horizontal();
        for (int line = 0; line < words.length; line++) words[line] = words[line] >>> 16;
        var pool = new LevelSpritePresentation.BackgroundScroll(words,
                LevelFrameRuntimeAccess.shownCameraY(level) - 0x500 + Sonic3kZoneFeatureProvider.LRZ_DEPARTING_POOL_SHIFT,
                null, displayed.period() & -POOL_PERIOD);
        LevelFrameRuntimeAccess.drawInRoom(level, context.graphicsManager(), POOL_END,
                () -> HczBgHighPriorityTileRenderer.render(context, false, mask, pool));
    }
}
