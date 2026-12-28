package com.openggf.game.sonic3k;

import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.internal.DonorSuperSonicArt;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** An earlier Sonic sheet always uses four shades, even when it has no powered poses. */
record BorrowedSuperSonic(DonorSuperSonicArt.Presentation presentation) {
    static BorrowedSuperSonic load(AbstractPlayableSprite player) {
        // Isolated runs (Time Attack and racing) retain their original animation state.
        if (!CrossGameFeatureInternalAccess.separateMoveArt(player)
                || !GameplayRunRouting.currentPolicy().teamSwitch()) return null;
        var presentation = CrossGameFeatureInternalAccess.superSonicArt(player);
        if (presentation == null && !CrossGameFeatureInternalAccess.donatedArt(player)) return null;
        return new BorrowedSuperSonic(presentation);
    }

    SpriteAnimationSet scripts() {
        return presentation == null ? null : presentation.scripts();
    }

    static byte[] expandHostRamp(byte[] host) {
        // PalCycle_SuperSonic (sonic3k.asm:4865-4875) runs light to dark.
        // Earlier sheets run dark to light. For Hyper or a sheet without Super art,
        // map both middle slots to the ROM midtone.
        return new byte[] {host[4], host[5], host[2], host[3], host[2], host[3], host[0], host[1]};
    }
}
