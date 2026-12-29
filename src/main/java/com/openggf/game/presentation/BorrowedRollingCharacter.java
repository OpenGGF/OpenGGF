package com.openggf.game.presentation;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CharacterKey;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.managers.TailsTailPose;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.io.IOException;

/**
 * The leading character's borrowed rolling pictures, for a stage that always shows the player
 * curled up. The sheet, scripts and colours come from the source that dresses the same character
 * in the levels. The colours stay on the source's own palette rows, so a stage keeps lines 0-3.
 *
 * @param artOwner dynamic-art owner name, as the level load names it
 * @param roll     the ordinary roll script
 * @param fastRoll the script for high speed, or {@code roll} when the source has only one
 * @param body     the character's renderer
 * @param tails    the separate rotating tails, or {@code null} when the character has none
 */
public record BorrowedRollingCharacter(String artOwner, SpriteAnimationScript roll, SpriteAnimationScript fastRoll,
                                       PlayerSpriteRenderer body, PlayerSpriteRenderer tails, boolean separateTailArt) {
    /** The parent animation byte that selects the directional tails ({@code Obj05AniSelection}, s2.asm:41770-41776). */
    private static final int TAILS_ROLL = 2;

    /** Returns {@code null} when the leader wears the host's art, or the source has no usable roll. */
    public static BorrowedRollingCharacter load(GraphicsManager graphics) throws IOException {
        String code = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        CharacterKey key = code == null ? null : CharacterKey.parsePersisted(code);
        CrossGameFeatureProvider source = CrossGameFeatureInternalAccess.mainArt();
        if (key == null || !key.isBuiltin() || source == null
                || !CrossGameFeatureInternalAccess.suppliesCharacter(source, key)) return null;
        SpriteArtSet art = source.loadPlayerSpriteArt(key.persisted());
        if (art == null || art.isEmpty()) return null;
        SpriteAnimationScript roll = script(art, source, key, CanonicalAnimation.ROLL);
        if (roll == null) return null;
        SpriteAnimationScript fast = script(art, source, key, CanonicalAnimation.ROLL2);
        PlayerSpriteRenderer body = renderer(art, source, graphics);
        PlayerSpriteRenderer tails = null;
        boolean separate = source.hasSeparateTailsTailArt();
        if (CharacterKey.TAILS.equals(key)) {
            SpriteArtSet tailArt = separate ? source.loadTailsTailArt() : art;
            // The tails load their own tiles, so they need a bank apart from the body's.
            if (tailArt != null && !tailArt.isEmpty()) tails = renderer(new SpriteArtSet(tailArt.artTiles(),
                    tailArt.mappingFrames(), tailArt.dplcFrames(), tailArt.paletteIndex(),
                    PatternAtlasRange.SIDEKICK_BANKS.base(), tailArt.frameDelay(), tailArt.bankSize(), null, null),
                    source, graphics);
        }
        return new BorrowedRollingCharacter(key.persisted(), roll, fast == null ? roll : fast, body, tails, separate);
    }

    /** The tails trail the direction of travel. The caller holds the pose between the native four-tick reads. */
    public TailsTailPose.Pose tailPose(int tick, boolean facingLeft, int velocityX, int velocityY) {
        return tails == null ? null : TailsTailPose.sample(separateTailArt, TAILS_ROLL, tick, facingLeft,
                velocityX / 256.0, velocityY / 256.0);
    }

    private static PlayerSpriteRenderer renderer(SpriteArtSet art, CrossGameFeatureProvider source,
                                                 GraphicsManager graphics) {
        var renderer = new PlayerSpriteRenderer(art, graphics);
        var context = source.getDonorRenderContext();
        if (context != null) {
            renderer.setRenderContext(context);
            var palette = context.getPalette(art.paletteIndex());
            if (palette != null) graphics.cachePaletteTexture(palette, context.getEffectivePaletteLine(art.paletteIndex()));
        }
        renderer.ensureCached(graphics);
        return renderer;
    }

    private static SpriteAnimationScript script(SpriteArtSet art, CrossGameFeatureProvider source, CharacterKey key,
                                                CanonicalAnimation animation) {
        int id = CrossGameFeatureInternalAccess.resolveDonorAnimation(source, key, animation);
        var script = id < 0 || art.animationSet() == null ? null : art.animationSet().getScript(id);
        if (script == null || script.frames() == null || script.frames().isEmpty()) return null;
        return script.frames().stream().allMatch(frame -> frame >= 0 && frame < art.mappingFrames().size())
                ? script : null;
    }
}
