package com.openggf.sprites.playable;

import com.openggf.audio.GameSound;
import com.openggf.game.CrossGameFeatureInternalAccess;

/** Internal ability-sound routing for an explicitly owned native performer. Ordinary players keep their native route. */
public interface PlayerAbilityAudio {
    void playAbilitySound(GameSound sound);

    static void play(AbstractPlayableSprite player, GameSound sound) {
        play(player,sound,player.currentAudioManager());
    }

    static void play(AbstractPlayableSprite player, GameSound sound, com.openggf.audio.AudioManager ordinaryAudio) {
        if (player.getPowerUpSpawner() instanceof PlayerAbilityAudio owner) owner.playAbilitySound(sound);
        else if (!CrossGameFeatureInternalAccess.playDonatedChargeSound(
                player.currentCrossGameFeatures(), player, ordinaryAudio, sound)) {
            ordinaryAudio.observeMovementSound(player, sound);
            ordinaryAudio.playSfx(sound);
        }
    }
}
