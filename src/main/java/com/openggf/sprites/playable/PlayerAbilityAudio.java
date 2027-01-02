package com.openggf.sprites.playable;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.audio.NativeAudioEffectCues;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

/** Internal ability-sound routing for an explicitly owned native performer. Ordinary players keep their native route. */
public interface PlayerAbilityAudio {
    void playAbilitySound(GameSound sound);

    /** A jump remains curled, and a spring or death can bypass the usual floor reset. */
    static void stopRoll(AbstractPlayableSprite player) {
        if (player.controller == null || !player.controller.holdingRollSound) return;
        player.controller.holdingRollSound = false;
        var audio = player.currentAudioManager();
        if (audio.getAudioProfile() instanceof NativeAudioEffectCues.HeldRoll) {
            // The host can have a simultaneous spring or hurt request on a different voice.
            audio.playSecondarySfx(GameSound.CHARGE_STOP);
        } else {
            play(player, GameSound.CHARGE_STOP, audio);
        }
    }

    static void play(AbstractPlayableSprite player, GameSound sound) {
        play(player,sound,player.currentAudioManager());
    }

    static void play(AbstractPlayableSprite player, GameSound sound, AudioManager ordinaryAudio) {
        if (ordinaryAudio != null) ordinaryAudio.observeMovementSound(player, sound);
        if (player.getPowerUpSpawner() instanceof PlayerAbilityAudio owner) {
            owner.playAbilitySound(sound);
            return;
        }
        if (CrossingMoves.playSound(player, ordinaryAudio, sound)) return;
        if (sound == GameSound.JUMP) stopRoll(player);
        if (sound == GameSound.ROLLING && ordinaryAudio != null
                && CrossGameFeatureInternalAccess.rollSoundProfile(player, ordinaryAudio)
                        instanceof NativeAudioEffectCues.HeldRoll) {
            // A timed charge has already started its own cue. Keep the movement
            // observation above even when native roll entry is silent.
            if (SpinDashState.timedChargeFrames(player) != 0
                    || (ordinaryAudio.getAudioProfile() instanceof NativeAudioEffectCues.HeldRoll
                        && CrossGameFeatureInternalAccess.movesFor(player) == null)) return;
            holdRoll(player);
        }
        if (!CrossGameFeatureInternalAccess.playDonatedAbilitySound(player, ordinaryAudio, sound)) {
            AudioManagerInternalAccess.playObservedAbilitySound(ordinaryAudio, sound);
        }
    }

    private static void holdRoll(AbstractPlayableSprite player) {
        // One shared voice. A teammate starting another roll replaces its previous owner.
        var sprites = player.currentSpriteManagerOrNull();
        if (sprites != null) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                member.controller.holdingRollSound = false;
            }
        }
        player.controller.holdingRollSound = true;
    }
}
