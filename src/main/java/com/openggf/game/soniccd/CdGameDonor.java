package com.openggf.game.soniccd;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.AnimationFamilies;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.internal.HostedGameDonor;
import com.openggf.game.soniccd.audio.CdFmSmpsLoader;
import com.openggf.game.soniccd.audio.CdFmSoundAssets;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.level.Palette;
import com.openggf.sprites.art.PlayerSpriteArtProvider;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/** Prepares CD Sonic and the detached MDINIT FM bank for a cartridge host. */
final class CdGameDonor implements HostedGameDonor.Source {
    private static final CdStagePayload ART_SOURCE = CdStagePayload.R11A;

    @Override
    public HostedGameDonor load(SonicConfigurationService config) throws IOException {
        try (var disc = new CdHostedMedia().openConfiguredMedia(config)) {
            var image = new CdStageLoader(disc).readStage(ART_SOURCE);
            var entry = CdStageCatalogue.entry(ART_SOURCE);
            var art = CdPlayerArt.load(image, entry);
            var palette = new Palette();
            // LevelStart loads Sonic's line from palette entry 3 (Level/Main.asm:240-243).
            palette.fromSegaFormat(image.paletteEntryFirstLine(entry.paletteTable(), 3));
            var effects = new CdFmSmpsLoader(CdFmSoundAssets.fromPrograms(disc.assets()));
            PlayerSpriteArtProvider playerArt = character ->
                    character != null && "sonic".equalsIgnoreCase(character.trim()) ? art : null;
            return new HostedGameDonor(CAPABILITIES, playerArt, palette,
                    SonicCdAudioProfile.forDonation(), effects);
        }
    }

    /**
     * CD Sonic's native vocabulary for cartridge donation: Ani_Sonic's first $1F entries keep
     * Sonic 1's order (scddisasm src/Level/_Objects/Sonic/Data/Animations.asm:2-30), then CD's
     * own entries.
     */
    static final DonorCapabilities CAPABILITIES = new Capabilities("/animation-families/s1.json");

    /**
     * The disc host's declaration for creator sheets. Binding installs each family on the host's
     * exact script, so the profile matches Ani_Sonic's lengths where CD runs longer than Sonic 1:
     * SonAni_Balance, SonAni_Skid and SonAni_Spring
     * (scddisasm src/Level/_Objects/Sonic/Data/Animations.asm:69-87).
     */
    static final DonorCapabilities HOST_CAPABILITIES = new Capabilities("/animation-families/cd.json");

    private static final class Capabilities implements DonorCapabilities {
        private static final Map<CanonicalAnimation, CanonicalAnimation> FALLBACKS = fallbacks();
        private final Map<Integer, AnimationFamilies.Binding> families;

        private Capabilities(String familyProfile) {
            families = AnimationFamilies.load(familyProfile);
        }

        private static Map<CanonicalAnimation, CanonicalAnimation> fallbacks() {
            var map = new EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
            for (var pose : CanonicalAnimation.values()) {
                if (CdAnimationIds.resolve(pose) >= 0) map.put(pose, pose);
            }
            // A sheet without a top-speed cycle keeps RUN in SonAni_Peelout's place.
            map.put(CanonicalAnimation.PEELOUT, CanonicalAnimation.RUN);
            return Map.copyOf(map);
        }

        @Override public Set<PlayerCharacter> getPlayableCharacters() { return Set.of(PlayerCharacter.SONIC_ALONE); }
        @Override public boolean hasSpindash() { return true; }
        @Override public boolean hasSuperTransform() { return false; }
        @Override public boolean hasHyperTransform() { return false; }
        @Override public boolean hasInstaShield() { return false; }
        @Override public boolean hasTailsFlight() { return false; }
        @Override public boolean hasElementalShields() { return false; }
        @Override public boolean hasSidekick() { return false; }
        @Override public Map<Integer, AnimationFamilies.Binding> getAnimationFamilies() { return families; }
        @Override public Map<CanonicalAnimation, CanonicalAnimation> getAnimationFallbacks() { return FALLBACKS; }
        @Override public int resolveNativeId(CanonicalAnimation pose) { return CdAnimationIds.resolve(pose); }
        @Override public PlayerSpriteArtProvider getPlayerArtProvider(RomByteReader reader) { return null; }
    }
}
