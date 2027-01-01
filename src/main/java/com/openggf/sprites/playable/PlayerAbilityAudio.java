package com.openggf.sprites.playable;

import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.game.CrossGameFeatureInternalAccess;

/** Internal ability-sound routing for an explicitly owned native performer. Ordinary players keep their native route. */
public interface PlayerAbilityAudio {
    void playAbilitySound(GameSound sound);

    static void play(AbstractPlayableSprite player, GameSound sound) {
        play(player,sound,player.currentAudioManager());
    }

    static void play(AbstractPlayableSprite player, GameSound sound, com.openggf.audio.AudioManager ordinaryAudio) {
        if (ordinaryAudio != null) ordinaryAudio.observeMovementSound(player, sound);
        if (player.getPowerUpSpawner() instanceof PlayerAbilityAudio owner) owner.playAbilitySound(sound);
        else if (!CrossingMoves.playSound(player, ordinaryAudio, sound)
                && !CrossGameFeatureInternalAccess.playDonatedAbilitySound(player, ordinaryAudio, sound)) {
            AudioManagerInternalAccess.playObservedAbilitySound(ordinaryAudio, sound);
        }
    }
}
