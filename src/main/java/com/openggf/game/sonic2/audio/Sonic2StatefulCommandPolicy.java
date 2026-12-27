package com.openggf.game.sonic2.audio;

import com.openggf.audio.session.SmpsFadeOutEffects;
import com.openggf.audio.session.SmpsStatefulCommandPolicy;
import com.openggf.audio.session.SmpsWriteProgram;
import com.openggf.audio.smps.SmpsSequencerHost.RestoreFadeRules;

/** Command side effects owned by the Sonic 2 Z80 sound driver. */
public final class Sonic2StatefulCommandPolicy implements SmpsStatefulCommandPolicy {
    public static final Sonic2StatefulCommandPolicy INSTANCE = new Sonic2StatefulCommandPolicy();
    private static final Identity IDENTITY = new Identity("sonic2-commands-v2-native-pause");
    // zUpdateEverything (s2.sounddriver.asm:411-429) runs the fade before
    // dispatch. zUpdateFadeIn (s2.sounddriver.asm:2725-2780) consumes even
    // the last wait and uses the PSG track volume without its envelope.
    private static final RestoreFadeRules RESTORE_FADE = new RestoreFadeRules(true, true, true);

    private Sonic2StatefulCommandPolicy() { }

    @Override
    public Identity identity() {
        return IDENTITY;
    }

    @Override
    public com.openggf.audio.session.SmpsNativePausePolicy nativePausePolicy() {
        return Sonic2NativePausePolicy.INSTANCE;
    }

    @Override
    public boolean suppressesSfxDuringOverride() {
        // zPlaySound_CheckRing jumps to zKillSFXPrio while 1upPlaying or
        // FadeInFlag is set (s2.sounddriver.asm:2118-2120); zPlayMusic's
        // extra-life branch sets 1upPlaying (:1712) and cfFadeInToPrevious
        // clears it (:3155).
        return true;
    }

    @Override
    public boolean releasesSfxSuppressionAtRestore() {
        // cfFadeInToPrevious raises FadeInFlag in the same breath (:3151),
        // and zUpdateFadeIn clears it only once FadeInCounter is zero
        // (:2736-2740).
        return false;
    }

    @Override
    public RestoreFadeRules restoreFadeRules() {
        return RESTORE_FADE;
    }

    @Override
    public SmpsFadeOutEffects fadeOutEffects() {
        // zFadeOutMusic (s2.sounddriver.asm:2423-2436) clears SpeedUpFlag
        // but leaves CurrentTempo and the active SFX alone.
        return new SmpsFadeOutEffects(false, false, true, SmpsWriteProgram.EMPTY);
    }

    @Override
    public boolean stopsSfxInChannelOrder() {
        // zStopSoundEffects (s2.sounddriver.asm:2344-2377, 2413-2418)
        // walks the six physical SFX tracks, restoring music after each.
        return true;
    }

    @Override
    public boolean stopsSfxWhenOverrideStarts() {
        // zPlayMusic calls zStopSoundEffects for every song under the
        // shipped ~~FixDriverBugs build (:1667-1672); the request path
        // already issues that stop ahead of each music load.
        return false;
    }
}
