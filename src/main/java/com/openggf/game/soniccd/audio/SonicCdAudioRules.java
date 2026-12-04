package com.openggf.game.soniccd.audio;

import com.openggf.audio.AudioRules;

/** FM defaults. The external music driver owns CDDA fade commands. */
public final class SonicCdAudioRules {
    public static final AudioRules RULES = AudioRules.DEFAULT;

    private SonicCdAudioRules() {}
}
