package com.openggf.game.sonic3k.events;

import com.openggf.game.mutation.LayoutMutationContext;
import com.openggf.game.mutation.LevelMutationSurface;
import com.openggf.game.mutation.MutationEffects;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.SeamlessTransitionResourceHandoff;
import com.openggf.level.resources.DeferredLevelResourceManifest;

import java.util.BitSet;

/** Retained background VRAM from MHZ1_BackgroundEvent's Load_Level call. */
record MhzActTransitionHandoff(Level previous, Sonic3kMHZEvents access, int adjustedCameraX)
        implements SeamlessTransitionResourceHandoff {
    @Override
    public DeferredLevelResourceManifest deferredResources() {
        return DeferredLevelResourceManifest.EMPTY;
    }

    @Override
    public void transferAfterTargetInit() {
        var manager = access.levelManager();
        var target = manager.getCurrentLevel();
        var events = ((com.openggf.game.sonic3k.Sonic3kLevelEventManager)
                access.module().getLevelEventProvider()).getMhzEvents();
        events.restoreAct1Transition(adjustedCameraX);
        // MHZ1_BackgroundEvent calls Clear_Switches, whose $20-byte clear
        // includes Anim_Counters after the $10-byte trigger array
        // (sonic3k.asm:112320-112336, 104330-104338).
        // The ordinary Animate_Tiles tail advances the cap from zero.
        S3kRuntimeStates.currentMhz(access.zoneRuntimeRegistry()).orElseThrow()
                .publishMushroomCapPositionCounter(0);
        manager.recomputeParallaxOnlyForCurrentFrame();
        // AnimateTiles_MHZ writes $80 words at tile $1B8 and $200 at $1D5.
        // MHZ1_BackgroundEvent calls Load_Level/LoadSolids without replacing
        // these VRAM ranges. Our reload reconstructs base art, whose slots
        // contain unrelated glyphs until the next Animate_Tiles pass. Retain
        // the previous level's final DMA pixels instead of ticking animation
        // again (which would also advance the mushroom-cap counter).
        // The ordinary Animate_Tiles pass follows ScreenEvents and can
        // replace these pixels on the same iteration.
        var context = new LayoutMutationContext(LevelMutationSurface.forLevel(target), manager::applyMutationEffects);
        access.zoneLayoutMutationPipeline().applyImmediately(mutation -> {
            BitSet changed = new BitSet();
            copyRange(mutation.surface(), 0x1B8, 8, changed);
            copyRange(mutation.surface(), 0x1D5, 32, changed);
            return new MutationEffects(changed, true, false, false, false, false, false);
        }, context);
    }

    private void copyRange(LevelMutationSurface target, int first, int count, BitSet changed) {
        for (int tile = first; tile < first + count; tile++) {
            Pattern retained = new Pattern();
            retained.copyFrom(previous.getPattern(tile));
            target.setPattern(tile, retained);
            changed.set(tile);
        }
    }
}
