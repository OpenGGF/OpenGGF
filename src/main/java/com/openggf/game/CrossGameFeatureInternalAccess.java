package com.openggf.game;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Engine-only reads of the donation in force, deliberately outside the creator-facing Mod API. */
public final class CrossGameFeatureInternalAccess {
    private CrossGameFeatureInternalAccess() { }

    public static java.util.Map<Character, CharacterPresentation.Image> nameFont(CrossGameFeatureProvider donation)
            throws java.io.IOException { return donation.donorNameFont(); }

    public static com.openggf.level.Pattern[] loadLifeArt(CrossGameFeatureProvider donation, String character)
            throws java.io.IOException {
        return donation.loadLifeArt(character);
    }

    /** Whether the donor owns this built-in sheet; otherwise native followers retain host art. */
    public static boolean suppliesCharacter(CrossGameFeatureProvider donation, CharacterKey character) {
        return donation.suppliesCharacter(character);
    }

    /** Creator keys and unknown names still go through the registry's own resolution and fallback. */
    public static boolean supportsConfiguredSidekick(DonorCapabilities host, String code) {
        var character = CrossGameFeatureProvider.builtinArchetype(code);
        return character == null || host.getPlayableCharacters().contains(character)
                || (CrossGameFeatureProvider.isActive() && suppliesCharacter(GameServices.crossGameFeatures(),
                        CharacterKey.builtin(code.trim().toLowerCase(java.util.Locale.ROOT))));
    }

    public static boolean playDonatedChargeSound(CrossGameFeatureProvider donation, AbstractPlayableSprite player,
                                                  AudioManager audio, GameSound sound) {
        return donation.playDonatedChargeSound(player, audio, sound);
    }

    /** Stock save-menu selections must be supplied by an active hosted donor. */
    public static boolean allowsHostedDonorCharacter(CrossGameFeatureProvider donation, String code) {
        return donation.allowsHostedDonorCharacter(code);
    }

    /**
     * The donor's own number for a pose of a built-in character it supplies.
     *
     * @return the donor's animation ID, or -1 when the donor has no such character or pose
     */
    public static int resolveDonorAnimation(CrossGameFeatureProvider donation, CharacterKey character,
                                            CanonicalAnimation animation) {
        return donation.resolveDonorAnimation(character, animation);
    }

    /** Adapts a donor Super Sonic animation set so donated Sonic's 0x200+ family IDs resolve cleanly. */
    public static com.openggf.sprites.animation.SpriteAnimationSet adaptSuperAnimationSet(
            CrossGameFeatureProvider donation,
            com.openggf.sprites.animation.SpriteAnimationSet superAnimSet,
            com.openggf.sprites.animation.SpriteAnimationSet normalAnimSet) {
        return donation == null ? superAnimSet : donation.adaptSuperAnimationSet(superAnimSet, normalAnimSet);
    }
}
