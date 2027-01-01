package com.openggf.game.soniccd;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.AnimationFamilies;
import com.openggf.game.AnimationVocabulary;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.internal.HostedGameDonor;
import com.openggf.game.internal.MediaCheckProgress;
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
    // Palmtree Panic leaves grip mappings blank. Tidal Tempest has both scripts' tiles
    // and Sonic's underwater colours. Its breakable pole uses the sideways PlayerHangAnim
    // (loc_206A80, objects/r4/break_pole.asm:39-45). Wacky Workbench uses the upright
    // PlayerHang2Anim on bars (PlayerCheckHangBarAttach, objects/r6/player.asm:305-317).
    private static final CdStagePayload ART_SOURCE = CdStagePayload.R41A;

    static DonorCapabilities capabilities() {
        return CAPABILITIES;
    }

    static com.openggf.game.coop.CoopPortrait preview(SonicConfigurationService config) throws IOException {
        try (var disc = new CdHostedMedia().openForPlayer(config, MediaCheckProgress.NONE)) {
            var image = new CdStageLoader(disc).readStage(ART_SOURCE);
            var entry = CdStageCatalogue.entry(ART_SOURCE);
            return new com.openggf.game.coop.CoopPortrait(CdPlayerArt.loadForDonation(image, entry),
                    CdPlayerArt.normalPalette(image, entry), CAPABILITIES);
        }
    }

    static com.openggf.game.internal.DonorLifeArt.Portrait portrait(SonicConfigurationService config) throws IOException {
        try (var disc = new CdHostedMedia().openForPlayer(config, MediaCheckProgress.NONE)) {
            var image = new CdStageLoader(disc).readStage(ART_SOURCE);
            var palette = CdPlayerArt.normalPalette(image, CdStageCatalogue.entry(ART_SOURCE));
            int icons = com.openggf.game.soniccd.objects.art.CdObjectCatalogue.entry(ART_SOURCE).lifeIconArt();
            int zone = com.openggf.game.soniccd.level.CdLevel.nativeTimeZone(ART_SOURCE.stage().period());
            return new com.openggf.game.internal.DonorLifeArt.Portrait(
                    com.openggf.util.PatternDecompressor.fromBytes(image.slice(icons + zone * 128, 128)), palette);
        }
    }

    @Override
    public HostedGameDonor load(SonicConfigurationService config) throws IOException {
        try (var disc = new CdHostedMedia().openForPlayer(config, MediaCheckProgress.NONE)) {
            var image = new CdStageLoader(disc).readStage(ART_SOURCE);
            var entry = CdStageCatalogue.entry(ART_SOURCE);
            var art = CdPlayerArt.loadForDonation(image, entry);
            var palette = CdPlayerArt.normalPalette(image, entry);
            var audio = SonicCdAudioProfile.forDonation();
            var effects = CdFmSmpsLoader.forDonation(CdFmSoundAssets.fromPrograms(disc.assets()), audio);
            PlayerSpriteArtProvider playerArt = character ->
                    character != null && "sonic".equalsIgnoreCase(character.trim()) ? art : null;
            // InitStageLoadWaterPalette (r4/main.asm:297-301) loads entry 0.
            var underwater = new Palette();
            underwater.fromSegaFormat(image.paletteEntryFirstLine(entry.paletteTable(), 0));
            return new HostedGameDonor(CAPABILITIES, playerArt, palette, underwater,
                    audio, effects);
        }
    }

    /**
     * CD Sonic's native vocabulary for cartridge donation: Ani_Sonic's first $1F entries keep
     * Sonic 1's order (scddisasm src/Level/_Objects/Sonic/Data/Animations.asm:2-30), then CD's
     * own entries. A host requesting state 4 has already turned toward the drop.
     * Keep the backwards alias for creator sheets bound to CD itself.
     */
    static final DonorCapabilities CAPABILITIES = new Capabilities(CanonicalAnimation.BALANCE);

    /**
     * The disc host's declaration for creator sheets. Binding installs each family on the host's
     * exact script, so the profile matches Ani_Sonic's lengths where CD runs longer than Sonic 1:
     * SonAni_Balance, SonAni_Skid and SonAni_Spring
     * (scddisasm src/Level/_Objects/Sonic/Data/Animations.asm:69-87).
     */
    static final DonorCapabilities HOST_CAPABILITIES = new Capabilities(CanonicalAnimation.BALANCE3);

    private static final class Capabilities implements DonorCapabilities {
        private static final Map<Integer, AnimationFamilies.Binding> FAMILIES =
                AnimationFamilies.load("/animation-families/cd.json");
        private final AnimationVocabulary vocabulary;

        private Capabilities(CanonicalAnimation balance4) {
            vocabulary = new AnimationVocabulary(FAMILIES, buildCompatibility(balance4));
        }

        private static Map<CanonicalAnimation, CanonicalAnimation> buildCompatibility(CanonicalAnimation balance4) {
            var map = new EnumMap<CanonicalAnimation, CanonicalAnimation>(CanonicalAnimation.class);
            for (var binding : FAMILIES.values()) {
                if (binding.animation() != null) map.put(binding.animation(), binding.animation());
            }
            map.putAll(Map.ofEntries(
                    // Shared-family equivalents in Sonic CD
                    Map.entry(CanonicalAnimation.SKID,           CanonicalAnimation.STOP),
                    Map.entry(CanonicalAnimation.BUBBLE,         CanonicalAnimation.GET_AIR),
                    Map.entry(CanonicalAnimation.SLIDE,          CanonicalAnimation.WATER_SLIDE),
                    Map.entry(CanonicalAnimation.HURT_FALL,      CanonicalAnimation.WATER_SLIDE),
                    Map.entry(CanonicalAnimation.HURT_INTRO,     CanonicalAnimation.WATER_SLIDE),
                    Map.entry(CanonicalAnimation.HURT2,          CanonicalAnimation.HURT),
                    Map.entry(CanonicalAnimation.BLANK,          CanonicalAnimation.NULL_ANIM),
                    // Non-native poses -> nearest CD native script
                    Map.entry(CanonicalAnimation.SPINDASH,       CanonicalAnimation.ROLL),
                    Map.entry(CanonicalAnimation.BALANCE2,       CanonicalAnimation.BALANCE),
                    Map.entry(CanonicalAnimation.BALANCE4,       balance4),
                    Map.entry(CanonicalAnimation.HANG2,          CanonicalAnimation.HANG),
                    Map.entry(CanonicalAnimation.TAILS_CARRIED,  CanonicalAnimation.HANG),
                    Map.entry(CanonicalAnimation.BLINK,          CanonicalAnimation.WAIT),
                    Map.entry(CanonicalAnimation.GET_UP,         CanonicalAnimation.WAIT),
                    Map.entry(CanonicalAnimation.VICTORY,        CanonicalAnimation.WAIT),
                    Map.entry(CanonicalAnimation.SUPER_TRANSFORM, CanonicalAnimation.WAIT),
                    Map.entry(CanonicalAnimation.GLIDE,          CanonicalAnimation.FLOAT2),
                    Map.entry(CanonicalAnimation.GLIDE_DROP,     CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.GLIDE_LAND,     CanonicalAnimation.WAIT),
                    Map.entry(CanonicalAnimation.GLIDE_SLIDE,    CanonicalAnimation.PUSH),
                    Map.entry(CanonicalAnimation.FLY,            CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.TAILS_FLY,      CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.TAILS_FLY_ASCEND, CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.TAILS_FLY_CARRY, CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.TAILS_FLY_CARRY_ASCEND, CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.TAILS_FLY_TIRED, CanonicalAnimation.SPRING),
                    Map.entry(CanonicalAnimation.TAILS_SWIM,     CanonicalAnimation.FLOAT2),
                    Map.entry(CanonicalAnimation.TAILS_SWIM_ASCEND, CanonicalAnimation.FLOAT2),
                    Map.entry(CanonicalAnimation.TAILS_SWIM_CARRY, CanonicalAnimation.FLOAT2),
                    Map.entry(CanonicalAnimation.TAILS_SWIM_TIRED, CanonicalAnimation.FLOAT2),
                    Map.entry(CanonicalAnimation.HOMING_DIVE,    CanonicalAnimation.ROLL),
                    Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD, CanonicalAnimation.ROLL),
                    Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD_UP, CanonicalAnimation.ROLL),
                    Map.entry(CanonicalAnimation.HOMING_DIVE_UP, CanonicalAnimation.ROLL),
                    Map.entry(CanonicalAnimation.HOMING_DIVE_FORWARD_DOWN, CanonicalAnimation.ROLL),
                    Map.entry(CanonicalAnimation.HOMING_DIVE_DOWN, CanonicalAnimation.ROLL)
            ));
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
        @Override public Map<Integer, AnimationFamilies.Binding> getAnimationFamilies() { return FAMILIES; }
        @Override public Map<CanonicalAnimation, CanonicalAnimation> getAnimationFallbacks() { return vocabulary.fallbacks(); }
        @Override public int resolveNativeId(CanonicalAnimation pose) {
            if (pose == CanonicalAnimation.BALANCE4) return vocabulary.resolve(vocabulary.fallbacks().get(pose));
            int familyId = vocabulary.resolve(pose);
            return familyId >= 0 ? familyId : CdAnimationIds.resolveNative(pose);
        }
        @Override public PlayerSpriteArtProvider getPlayerArtProvider(RomByteReader reader) { return null; }
    }
}
