package com.openggf.game;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.game.launch.DonationPlan;
import com.openggf.game.rules.GameRules;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;

import java.util.List;
import java.util.Map;

/** Resources are shared by source game. Decisions are per original launch slot. */
record TeamDonations(DonationPlan plan, Map<GameId, CrossGameFeatureProvider> sources,
                     List<GameRules> rules, GameRules sharedRules, Map<GameSound, Integer> hostSounds) {
    TeamDonations {
        sources = Map.copyOf(sources);
        rules = List.copyOf(rules);
        hostSounds = Map.copyOf(hostSounds);
    }

    DonationPlan.Member member(AbstractPlayableSprite player) {
        if (player == null) return null;
        int slot = PlayableSpriteInternalAccess.launchTeamSlot(player);
        if (slot < 0 || slot >= plan.members().size()) return null;
        var member = plan.members().get(slot);
        // A scripted follower, creator replacement or existing save can have a different identity.
        return member.character().equals(player.characterKey()) ? member : null;
    }

    GameRules rulesFor(AbstractPlayableSprite player, GameRules host) {
        int slot = PlayableSpriteInternalAccess.launchTeamSlot(player);
        if (slot < 0) return host; // Scripted followers are outside the player's roster.
        // A native save can supply a different player at this position. Only the two
        // shared movement rules follow that player, never the configured slot's abilities.
        return member(player) == null ? sharedRules : rules.get(slot);
    }

    CrossGameFeatureProvider art(AbstractPlayableSprite player) {
        var member = member(player);
        return member == null ? null : sources.get(member.sprites());
    }

    CrossGameFeatureProvider leadArt(String character) {
        var member = plan.members().getFirst();
        return member.character().persisted().equalsIgnoreCase(character) ? sources.get(member.sprites()) : null;
    }

    CrossGameFeatureProvider moves(AbstractPlayableSprite player) {
        var member = member(player);
        return member == null ? null : sources.get(member.moves());
    }

    CrossGameFeatureProvider charge(AbstractPlayableSprite player) {
        var member = member(player);
        return member == null ? null : sources.get(member.charge());
    }

    CrossGameFeatureProvider shield() {
        for (var member : plan.members()) {
            var source = sources.get(member.instaShield());
            if (source != null && source.getDonorInstaShieldFactory() != null) return source;
        }
        return null;
    }

    /** A missing ability cue can come from the move itself. No other player's fallback map is consulted. */
    boolean playSound(AbstractPlayableSprite player, AudioManager audio, GameSound sound) {
        var member = member(player);
        if (member == null || audio == null) return false;
        var selected = sources.get(member.sound());
        if (selected == null && hostSounds.containsKey(sound)) return false;
        if (selected != null && selected.playSourceSound(audio, sound)) return true;
        var fallback = sources.get(switch (sound) {
            case SPINDASH_CHARGE, SPINDASH_RELEASE, CHARGE_STOP -> member.charge();
            case INSTA_SHIELD -> member.instaShield();
            default -> member.moves();
        });
        if (fallback != null && fallback != selected && fallback.playSourceSound(audio, sound)) return true;
        // Some hosts have a roll but no spin dash. Keep the original release event for
        // observers, and use that roll only if neither the host nor a donor has the cue.
        if (sound == GameSound.SPINDASH_RELEASE && !hostSounds.containsKey(sound)
                && (member.specialMove() == DonationPlan.SpecialMove.DROP_DASH
                    || member.specialMove() == DonationPlan.SpecialMove.HOMING_ATTACK)
                && hostSounds.containsKey(GameSound.ROLLING)) {
            AudioManagerInternalAccess.playObservedAbilitySound(audio, GameSound.ROLLING);
            return true;
        }
        return false;
    }
}
