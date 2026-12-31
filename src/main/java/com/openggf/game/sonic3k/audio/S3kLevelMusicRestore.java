package com.openggf.game.sonic3k.audio;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Native Restore_LevelMusic selection, evaluated at the restore boundary. */
public final class S3kLevelMusicRestore {
    private S3kLevelMusicRestore() { }

    /** Direct boss writes (e.g. loc_76AC8), loc_85CA4 and Obj_Song_Fade_Transition. */
    public static void playCurrent(ObjectServices services, int music) {
        select(services, music);
        services.playMusic(music);
    }

    public static void select(ObjectServices services, int music) {
        if (services.levelEventProvider() instanceof Sonic3kLevelEventManager events) {
            events.selectCurrentMusic(music);
        }
    }

    public static void fadeSanctuaryMusic(ObjectServices services, boolean restore) {
        if (services.levelEventProvider() instanceof Sonic3kLevelEventManager events) {
            services.fadeOutMusic();
            events.startSanctuaryMusicFade(restore);
        }
    }

    /** Store the apparent track and resolve what should play on this tick. */
    public static int resolve(ObjectServices services, int fallbackMusic) {
        int apparentMusic = services.getApparentLevelMusicId();
        int music = apparentMusic >= 0 ? apparentMusic : fallbackMusic;
        // Restore_LevelMusic stores the playlist entry even if P1 is still invincible.
        select(services, music);
        return resolve(music, services.playerQuery().mainPlayerOrNull());
    }

    public static int resolve(int apparentMusic, PlayableEntity primaryPlayer) {
        // Restore_LevelMusic uses Apparent_zone_and_act, then P1 status_secondary bit 1.
        return primaryPlayer instanceof AbstractPlayableSprite player && (player.getInvincibleFrames() > 0 || player.isSuperSonic())
                ? Sonic3kMusic.INVINCIBILITY.id : apparentMusic;
    }
}
