package com.openggf.sprites.playable;

import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.NativeAudioEffectCues;
import com.openggf.sprites.managers.SpinDashState;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.game.CrossGameFeatureInternalAccess;

/** Internal ability-sound routing for an explicitly owned native performer. Ordinary players keep their native route. */
public interface PlayerAbilityAudio {
    void playAbilitySound(GameSound sound);

    /** A jump remains curled, and a spring or death can bypass the usual floor reset. */
    static void stopRoll(AbstractPlayableSprite player) {
        if (player.controller == null || !player.controller.holdingRollSound) return;
        player.controller.holdingRollSound = false;
        play(player, GameSound.CHARGE_STOP);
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
                && SpinDashState.timedChargeFrames(player) == 0
                && CrossGameFeatureInternalAccess.rollSoundProfile(player, ordinaryAudio)
                        instanceof NativeAudioEffectCues.HeldRoll) {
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
