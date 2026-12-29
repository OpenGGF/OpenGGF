package com.openggf.game.sonic3k.objects;

import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameId;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Immutable donor sheets share virtual tile IDs, even when team members use different palettes. */
final class BorrowedFormArt {
    // Above the shield owner banks (+$1000) and snowboard sheets (+$2000, +$4000).
    private static final int BANK_SIZE = 0x100;
    static final int FLICKIES = PatternAtlasRange.TRANSIENT_EFFECTS.base() + 0x6000;
    static final int HYPER_STARS = FLICKIES + BANK_SIZE;

    private BorrowedFormArt() {}

    static boolean usesDonor(AbstractPlayableSprite owner) {
        var moves = CrossGameFeatureInternalAccess.movesFor(owner);
        return moves != null && GameId.S3K.code().equals(moves.getDonorGameId());
    }

    static Sonic3kObjectArtProvider shieldProvider(ObjectServices services, AbstractPlayableSprite owner) {
        var module = services.gameModule();
        var nativeArt = module == null ? null : Sonic3kObjectArtProvider.of(module.getObjectArtProvider());
        return nativeArt != null ? nativeArt
                : Sonic3kObjectArtProvider.of(CrossGameFeatureInternalAccess.effectArtFor(owner));
    }

    static PatternSpriteRenderer renderer(ObjectServices services, AbstractPlayableSprite owner, String key, int base) {
        var renderer = CrossGameFeatureInternalAccess.effectArtFor(owner).getRenderer(key);
        // A level reload or rewind can invalidate residency while the renderer survives.
        renderer.ensurePatternsCached(services.graphicsManager(), base);
        return renderer;
    }

    /**
     * The Hyper stars use colours 1, 12 and 13, which no form cycle writes. An earlier game's body
     * keeps black and reds there, so its stars take the move source's line instead.
     */
    static int starPalette(AbstractPlayableSprite owner) {
        if (!GameId.S3K.code().equals(owner.currentCrossGameFeatures().getDonorGameId())) {
            var effects = CrossGameFeatureInternalAccess.effectPaletteFor(owner);
            if (effects != null) return effects.getEffectivePaletteLine(0);
        }
        return palette(owner);
    }

    static int palette(AbstractPlayableSprite owner) {
        var body = owner.getSpriteRenderer();
        var context = body == null ? null : body.getRenderContext();
        return context == null ? 0 : context.getEffectivePaletteLine(0);
    }
}
