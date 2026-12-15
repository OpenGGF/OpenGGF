package com.openggf.audio;

import com.openggf.audio.GameAudioProfile.MusicDuringOverridePolicy;
import com.openggf.audio.GameAudioProfile.MusicOverrideRetriggerPolicy;
import com.openggf.audio.GameAudioProfile.OrdinaryMusicSfxPolicy;
import com.openggf.audio.GameAudioProfile.SegaPcmPlaybackPolicy;
import com.openggf.audio.GameAudioProfile.SpeedMode;
import com.openggf.audio.GameAudioProfile.SystemCommandDuringOverridePolicy;
import com.openggf.game.ModApi;

import java.util.Objects;

/** Immutable playback rules, independent of the source's sound catalogue and loaders. */
@ModApi
public record AudioRules(
        MusicDuringOverridePolicy musicDuringOverride,
        MusicOverrideRetriggerPolicy musicOverrideRetrigger,
        SystemCommandDuringOverridePolicy systemCommandDuringOverride,
        OrdinaryMusicSfxPolicy ordinaryMusicSfx,
        SegaPcmPlaybackPolicy segaPcmPlayback,
        boolean sfxBlockedDuringRestoreFadeIn,
        SpeedMode speedShoesMode,
        int speedShoesMultiplier,
        int fadeOutSteps,
        int fadeOutDelay) {

    /** Compatibility defaults for standalone sources and managers without a source. */
    public static final AudioRules DEFAULT = new AudioRules(
            MusicDuringOverridePolicy.REPLACE_IMMEDIATELY,
            MusicOverrideRetriggerPolicy.IGNORE,
            SystemCommandDuringOverridePolicy.APPLY,
            OrdinaryMusicSfxPolicy.STOP_ALL,
            SegaPcmPlaybackPolicy.MIX_WITH_ACTIVE,
            true, SpeedMode.TEMPO_SWAP, 0x08, 0x28, 3);

    public AudioRules {
        Objects.requireNonNull(musicDuringOverride, "musicDuringOverride");
        Objects.requireNonNull(musicOverrideRetrigger, "musicOverrideRetrigger");
        Objects.requireNonNull(systemCommandDuringOverride, "systemCommandDuringOverride");
        Objects.requireNonNull(ordinaryMusicSfx, "ordinaryMusicSfx");
        Objects.requireNonNull(segaPcmPlayback, "segaPcmPlayback");
        Objects.requireNonNull(speedShoesMode, "speedShoesMode");
    }
}
