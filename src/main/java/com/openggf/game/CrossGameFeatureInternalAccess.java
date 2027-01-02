package com.openggf.game;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.game.launch.DonationPlan.SpecialMove;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Engine-only reads of the donation in force, deliberately outside the creator-facing Mod API. */
public final class CrossGameFeatureInternalAccess {
    private CrossGameFeatureInternalAccess() { }

    /** The root holds no default art in custom mode. A native slot therefore cannot borrow by accident. */
    public static CrossGameFeatureProvider artFor(CrossGameFeatureProvider root, AbstractPlayableSprite player) {
        if (root == null || root.team() == null) return root;
        var source = root.team().art(player);
        return source != null ? source : root;
    }

    public static CrossGameFeatureProvider mainArt() {
        if (!CrossGameFeatureProvider.isActive()) return null;
        var root = GameServices.crossGameFeatures();
        var team = root.team();
        if (team == null) return root;
        String character = com.openggf.game.session.ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        return team.leadArt(character);
    }

    public static boolean usesS3kLeadArt() {
        var art = mainArt();
        return art != null && GameId.S3K.code().equals(art.getDonorGameId());
    }

    public static boolean donatedArt(AbstractPlayableSprite player) {
        return CrossGameFeatureProvider.isActive() && player != null
                && player.currentCrossGameFeatures().getDonorGameId() != null;
    }

    /** The game this player's art is borrowed from, or null for the running game's own. */
    public static String artGame(AbstractPlayableSprite player) {
        return donatedArt(player) ? player.currentCrossGameFeatures().getDonorGameId() : null;
    }

    /** True when scripts supplied with the move would address a different player's sprite sheet. */
    public static boolean separateMoveArt(AbstractPlayableSprite player) {
        if (!CrossGameFeatureProvider.isActive()) return false;
        var team = GameServices.crossGameFeatures().team();
        var member = team == null ? null : team.member(player);
        return member != null && member.moves() != member.sprites();
    }

    /** Only an actual configured roster member inherits the move saved on its card. */
    public static SpecialMove specialMoveFor(AbstractPlayableSprite player) {
        if (!CrossGameFeatureProvider.isActive()) return SpecialMove.ORIGINAL;
        var team = GameServices.crossGameFeatures().team();
        var member = team == null ? null : team.member(player);
        return member == null ? SpecialMove.ORIGINAL : member.specialMove();
    }

    public static boolean anyDonatedArt() {
        var plan = customTeam();
        return plan == null ? CrossGameFeatureProvider.isActive()
                : plan.members().stream().anyMatch(member -> member.sprites() != plan.host());
    }

    public static com.openggf.game.launch.DonationPlan customTeam() {
        if (!CrossGameFeatureProvider.isActive()) return null;
        var team = GameServices.crossGameFeatures().team();
        return team == null ? null : team.plan();
    }

    public static com.openggf.game.rules.GameRules rulesFor(AbstractPlayableSprite player,
                                                            com.openggf.game.rules.GameRules host) {
        var root = GameServices.crossGameFeatures();
        var team = root.team();
        if (team != null) return team.rulesFor(player, host);
        var preset = root.presetFor(player);
        return preset == null ? host : preset.rules();
    }

    /** Returns null when the player has the host's own moves, even with borrowed sprites. */
    public static CrossGameFeatureProvider movesFor(AbstractPlayableSprite player) {
        if (!CrossGameFeatureProvider.isActive()) return null;
        var root = GameServices.crossGameFeatures();
        return root.team() == null ? root : root.team().moves(player);
    }

    /** Effects follow the move source even when a different cartridge supplies the sprite. */
    public static ObjectArtProvider effectArtFor(AbstractPlayableSprite player) {
        var moves = movesFor(player);
        return moves == null ? null : moves.effectArt();
    }

    /** The colours that go with {@link #effectArtFor}, separate from a borrowed body's own. */
    public static com.openggf.graphics.RenderContext effectPaletteFor(AbstractPlayableSprite player) {
        var moves = movesFor(player);
        return moves == null ? null : moves.getDonorRenderContext();
    }

    public static CrossGameFeatureProvider chargeFor(CrossGameFeatureProvider root, AbstractPlayableSprite player) {
        if (root == null || !CrossGameFeatureProvider.isActive()) return null;
        return root.team() == null ? root : root.team().charge(player);
    }

    public static CrossGameFeatureProvider instaShieldSource(CrossGameFeatureProvider root) {
        return root == null || root.team() == null ? root : root.team().shield();
    }

    public static java.util.Map<Character, CharacterPresentation.Image> nameFont(CrossGameFeatureProvider donation)
            throws java.io.IOException { return donation.donorNameFont(); }

    /** Uses the selected sprite source. Sheets without their own Super presentation return null. */
    public static com.openggf.game.internal.DonorSuperSonicArt.Presentation superSonicArt(AbstractPlayableSprite player) {
        return player.currentCrossGameFeatures().superSonicArt(player.currentGameModule());
    }

    public static com.openggf.level.Pattern[] loadLifeArt(CrossGameFeatureProvider donation, String character)
            throws java.io.IOException {
        return donation.loadLifeArt(character);
    }

    public static com.openggf.game.internal.DonorLifeArt.FinishArt borrowedFinishArt(AbstractPlayableSprite player) {
        if (!donatedArt(player) || !player.characterKey().isBuiltin()) return null;
        try {
            return player.currentCrossGameFeatures().finishArt(player.characterKey().persisted());
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    public static CharacterPresentation.SignFrame borrowedSignBoard(AbstractPlayableSprite player) {
        if (!donatedArt(player) || !player.characterKey().isBuiltin()) return null;
        return player.currentCrossGameFeatures().signBoard(player.characterKey());
    }

    /** The life bank matching a borrowed player's palette, or null for host art or a donor without an icon. */
    public static com.openggf.level.Pattern[] borrowedLifeArt(AbstractPlayableSprite player) throws java.io.IOException {
        if (!donatedArt(player) || !player.characterKey().isBuiltin()) return null;
        var donor = player.currentCrossGameFeatures();
        String character = player.characterKey().persisted();
        if (!donor.hasLifeArt() || !donor.suppliesCharacter(player.characterKey())) return null;
        var tiles = donor.loadLifeArt(character);
        return tiles.length < 4 ? null : tiles;
    }

    /** Whether the donor owns this built-in sheet; otherwise native followers retain host art. */
    public static boolean suppliesCharacter(CrossGameFeatureProvider donation, CharacterKey character) {
        return donation.suppliesCharacter(character);
    }

    /** Creator keys and unknown names still go through the registry's own resolution and fallback. */
    public static boolean supportsConfiguredSidekick(DonorCapabilities host, String code) {
        var character = CrossGameFeatureProvider.builtinArchetype(code);
        if (character == null || host.getPlayableCharacters().contains(character)) return true;
        if (!CrossGameFeatureProvider.isActive()) return false;
        CharacterKey key = CharacterKey.builtin(code.trim().toLowerCase(java.util.Locale.ROOT));
        var plan = customTeam();
        return plan == null ? suppliesCharacter(GameServices.crossGameFeatures(), key)
                : plan.members().stream().anyMatch(member -> member.character().equals(key));
    }

    /** Keep the move's own cue and driver unless the selected sound profile supplies a replacement. */
    public static void playTransformationSound(AbstractPlayableSprite player, CrossGameFeatureProvider source, int cue) {
        var team = CrossGameFeatureProvider.isActive() ? GameServices.crossGameFeatures().team() : null;
        var member = team == null ? null : team.member(player);
        if (member != null && member.sound() != member.moves()) {
            var selected = team.sources().get(member.sound());
            var profile = selected == null ? GameServices.module().getAudioProfile() : selected.sourceAudio();
            if (profile instanceof com.openggf.audio.NativeAudioEffectCues.SuperTransformation effect) {
                if (source == null && selected != null) {
                    // Native moves keep the host's request slot relative to Super music.
                    AudioManagerInternalAccess.playDonorForNativeRequest(
                            GameServices.audio(), cue, selected.getDonorGameId(), effect.transformationSfxId());
                    return;
                }
                source = selected;
                cue = effect.transformationSfxId();
            }
        }
        if (source == null) GameServices.audio().playSfx(cue);
        else GameServices.audio().playDonorSfx(source.getDonorGameId(), cue);
    }

    /** Sound selection follows the original team slot even after a leader change. */
    public static com.openggf.audio.GameAudioProfile rollSoundProfile(AbstractPlayableSprite player, AudioManager audio) {
        var team = CrossGameFeatureProvider.isActive() ? GameServices.crossGameFeatures().team() : null;
        var member = team == null ? null : team.member(player);
        var source = member == null ? null : team.sources().get(member.sound());
        return source == null ? audio.getAudioProfile() : source.sourceAudio();
    }

    /** A missing Spin Dash cue falls back to the charge source, just as in TeamDonations. */
    public static boolean heldChargeSound(AbstractPlayableSprite player, AudioManager audio) {
        var profile = rollSoundProfile(player, audio);
        if (profile instanceof com.openggf.audio.NativeAudioEffectCues.HeldRoll) return true;
        if (!CrossGameFeatureProvider.isActive()) return false;
        var root = GameServices.crossGameFeatures();
        if (root.team() != null && profile != null && profile.getSoundMap().containsKey(GameSound.SPINDASH_CHARGE)) {
            return false;
        }
        var source = chargeFor(root, player);
        return source != null && source.chargeIncludesRollSound();
    }

    public static boolean playDonatedAbilitySound(AbstractPlayableSprite player, AudioManager audio, GameSound sound) {
        // A timed spin dash already started its own rolling sound. Do not layer a
        // second host roll over it. The movement observer still sees both events.
        if (sound == GameSound.ROLLING && com.openggf.sprites.managers.SpinDashState.timedChargeFrames(player) != 0) {
            var charge = chargeFor(GameServices.crossGameFeatures(), player);
            if (charge != null && charge.chargeIncludesRollSound()) return true;
        }
        var team = GameServices.crossGameFeatures().team();
        if (team != null) return team.playSound(player, audio, sound);
        return player.currentCrossGameFeatures().playDonatedChargeSound(player, audio, sound);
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
