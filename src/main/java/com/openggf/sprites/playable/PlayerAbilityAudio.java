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

    static void stopRoll(AbstractPlayableSprite player) {
        if (player.controller != null && player.controller.heldMovementSound == GameSound.ROLLING) stopHeld(player);
    }

    static void stopCharge(AbstractPlayableSprite player) {
        if (player.controller != null && player.controller.heldMovementSound == GameSound.SPINDASH_CHARGE) stopHeld(player);
    }

    /** Native floor and stop routines request a stop even after a silent roll or jump. */
    static void nativeRollStop(AbstractPlayableSprite player, AudioManager audio) {
        if (audio == null || !(audio.getAudioProfile() instanceof NativeAudioEffectCues.HeldRoll)
                || CrossGameFeatureInternalAccess.movesFor(player) != null
                || !(CrossGameFeatureInternalAccess.rollSoundProfile(player, audio) instanceof NativeAudioEffectCues.HeldRoll)) return;
        // Do not interrupt a teammate or duplicate the held roll's own release.
        if (player.controller != null && player.controller.heldMovementSound != null) return;
        var sprites = player.currentSpriteManagerOrNull();
        if (sprites != null) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                if (member != player && member.controller.heldMovementSound != null) return;
            }
        }
        audio.playSfx(GameSound.CHARGE_STOP);
    }

    /** Preserve the gameplay timer when the original only interrupts the sound. */
    static void stopHeld(AbstractPlayableSprite player) {
        if (player.controller == null || player.controller.heldMovementSound == null) return;
        player.controller.heldMovementSound = null;
        var audio = player.currentAudioManager();
        if (audio.getAudioProfile() instanceof NativeAudioEffectCues.HeldRoll) {
            // The host can have a simultaneous spring or hurt request on a different voice.
            audio.playSecondarySfx(GameSound.CHARGE_STOP);
        } else {
            play(player, GameSound.CHARGE_STOP, audio);
        }
    }

    static void play(AbstractPlayableSprite player, GameSound sound) {
        play(player, sound, player.currentAudioManager());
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
        if (sound == GameSound.SPINDASH_CHARGE && ordinaryAudio != null
                && CrossGameFeatureInternalAccess.heldChargeSound(player, ordinaryAudio)) {
            hold(player, sound);
        } else if ((sound == GameSound.SPINDASH_RELEASE || sound == GameSound.CHARGE_STOP)
                && player.controller != null && player.controller.heldMovementSound == GameSound.SPINDASH_CHARGE) {
            player.controller.heldMovementSound = null;
        }
    }

    private static void holdRoll(AbstractPlayableSprite player) {
        hold(player, GameSound.ROLLING);
    }

    private static void hold(AbstractPlayableSprite player, GameSound sound) {
        // One shared voice. A teammate starting another roll or charge replaces its previous owner.
        var sprites = player.currentSpriteManagerOrNull();
        if (sprites != null) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                member.controller.heldMovementSound = null;
            }
        }
        player.controller.heldMovementSound = sound;
    }
}
