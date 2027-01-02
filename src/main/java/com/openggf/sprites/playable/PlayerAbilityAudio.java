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

    /** The normal dash release replaces the charge itself. */
    static void forgetCharge(AbstractPlayableSprite player) {
        if (player.controller != null && player.controller.heldMovementSound == GameSound.SPINDASH_CHARGE) {
            player.controller.heldMovementSound = null;
        }
    }

    /** Native floor and stop routines request a stop even after a silent roll or jump. */
    static void nativeRollStop(AbstractPlayableSprite player, AudioManager audio) {
        if (audio == null || !(audio.getAudioProfile() instanceof NativeAudioEffectCues.HeldRoll)
                || CrossGameFeatureInternalAccess.movesFor(player) != null
                || !(CrossGameFeatureInternalAccess.rollSoundProfile(player, audio) instanceof NativeAudioEffectCues.HeldRoll)) return;
        if (player.controller != null && player.controller.heldMovementSound == GameSound.ROLLING) return;
        forgetCharge(player);
        if (!teammateHoldsSound(player)) audio.playSfx(GameSound.CHARGE_STOP);
    }

    /** GetOffObject tests oPlayerCharge even for a standing Peel-Out (Object Solid.asm:31-35). */
    static void leavingPlatform(AbstractPlayableSprite player) {
        if (!SpinDashState.chargeUnderWay(player)) return;
        if (com.openggf.game.CrossGameFeatureProvider.isActive()) stopCharge(player);
        else nativeRollStop(player, player.currentAudioManager());
    }

    private static boolean teammateHoldsSound(AbstractPlayableSprite player) {
        var sprites = player.currentSpriteManagerOrNull();
        if (sprites != null) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                if (member != player && member.controller.heldMovementSound != null) return true;
            }
        }
        return false;
    }

    /** Preserve the gameplay timer when the original only interrupts the sound. */
    static void stopHeld(AbstractPlayableSprite player) {
        if (player.controller == null || player.controller.heldMovementSound == null) return;
        player.controller.heldMovementSound = null;
        if (teammateHoldsSound(player)) return;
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
        // Stock charges end only on the stage program's explicit requests. HurtPlayer
        // clears the timer without stopping the voice, and a spring can leave both active.
        if (sound == GameSound.SPINDASH_CHARGE && ordinaryAudio != null
                && com.openggf.game.CrossGameFeatureProvider.isActive()
                && CrossGameFeatureInternalAccess.heldChargeSound(player, ordinaryAudio)) {
            hold(player, sound);
        } else if (sound == GameSound.SPINDASH_RELEASE || sound == GameSound.CHARGE_STOP) {
            forgetCharge(player);
        }
    }

    private static void holdRoll(AbstractPlayableSprite player) {
        hold(player, GameSound.ROLLING);
    }

    private static void hold(AbstractPlayableSprite player, GameSound sound) {
        // Two charging players share the same voice until the last one stops.
        // A new ordinary roll still replaces the previous owner.
        var sprites = player.currentSpriteManagerOrNull();
        if (sprites != null) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                if (sound != GameSound.SPINDASH_CHARGE || member.controller.heldMovementSound != sound) {
                    member.controller.heldMovementSound = null;
                }
            }
        }
        player.controller.heldMovementSound = sound;
    }
}
