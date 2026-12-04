package com.openggf.audio;

import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioRules;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import com.openggf.game.soniccd.audio.SonicCdAudioRules;

/** Defaults for test fixtures that do not exercise custom playback rules. */
public final class AudioTestSupport {
    private AudioTestSupport() {}

    public static AudioRules rulesFor(GameAudioProfile profile) {
        if (profile instanceof Sonic3kAudioProfile) {
            return Sonic3kAudioRules.RULES;
        }
        if (profile instanceof SonicCdAudioProfile) {
            return SonicCdAudioRules.RULES;
        }
        return AudioRules.DEFAULT;
    }

    public static void installAudio(AudioManager audio, GameAudioProfile profile) {
        audio.setAudio(profile, rulesFor(profile));
    }

    public static void installAudio(AudioBackend backend, GameAudioProfile profile) {
        backend.setAudio(profile, rulesFor(profile));
    }
}
