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
    // zFadeOutMusic loads 0x28 steps at delay 6 (Sound/Z80 Sound Driver.asm:2306-2311).
    public static final AudioRules RULES = new AudioRules(
            MusicDuringOverridePolicy.REPLACE_IMMEDIATELY,
            MusicOverrideRetriggerPolicy.IGNORE,
            SystemCommandDuringOverridePolicy.APPLY,
            OrdinaryMusicSfxPolicy.STOP_ALL,
            SegaPcmPlaybackPolicy.MIX_WITH_ACTIVE,
            false,
            SpeedMode.FRAME_MULTIPLY, Sonic3kSmpsConstants.SPEED_MULTIPLIER_ON, 0x28, 6);

    private Sonic3kAudioRules() {}
}
