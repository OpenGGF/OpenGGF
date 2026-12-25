package com.openggf.game.sonic3k.audio;

import com.openggf.audio.AudioRules;
import com.openggf.audio.GameAudioProfile.MusicDuringOverridePolicy;
import com.openggf.audio.GameAudioProfile.MusicOverrideRetriggerPolicy;
import com.openggf.audio.GameAudioProfile.OrdinaryMusicSfxPolicy;
import com.openggf.audio.GameAudioProfile.SegaPcmPlaybackPolicy;
import com.openggf.audio.GameAudioProfile.SpeedMode;
import com.openggf.audio.GameAudioProfile.SystemCommandDuringOverridePolicy;

/** Defaults for generic admission and the native speed-up and fade timing. */
public final class Sonic3kAudioRules {
    // Level (sonic3k.asm:7536-7541) sends the fade through the SFX queue.
    // zUpdateMusic (Sound/Z80 Sound Driver.asm:662-716) clears both SFX
    // slots during a 1-up but keeps the requested song in zMusicNumber
    // until the pass after zFadeInToPrevious.
    // zFadeOutMusic loads 0x28 steps at delay 6 (Sound/Z80 Sound Driver.asm:2306-2311).
    public static final AudioRules RULES = new AudioRules(
            MusicDuringOverridePolicy.DEFER_UNTIL_RESTORE,
            MusicOverrideRetriggerPolicy.IGNORE,
            SystemCommandDuringOverridePolicy.DISCARD,
            OrdinaryMusicSfxPolicy.STOP_ALL,
            SegaPcmPlaybackPolicy.MIX_WITH_ACTIVE,
            false,
            SpeedMode.FRAME_MULTIPLY, Sonic3kSmpsConstants.SPEED_MULTIPLIER_ON, 0x28, 6);

    private Sonic3kAudioRules() {}
}
