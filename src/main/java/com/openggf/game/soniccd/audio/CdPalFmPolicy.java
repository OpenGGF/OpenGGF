package com.openggf.game.soniccd.audio;

import com.openggf.audio.session.LegacyCompatibilitySmpsPhysicalPolicy;
import com.openggf.audio.session.SmpsHardwareFrameBudget;
import com.openggf.audio.session.SmpsMusicActivation;
import com.openggf.audio.session.SmpsPhysicalPolicy;
import com.openggf.audio.session.SmpsWriteProgram;
import com.openggf.game.soniccd.CdReleaseVariant;

/**
 * The same European oscillator drives the FM voices and Timer B
 * ({@link CdFmSequencerConfig}). The output of the independent CD and PCM
 * players goes straight to the mixer at the device rate.
 */
enum CdPalFmPolicy implements SmpsPhysicalPolicy {
    INSTANCE;

    private static final Identity ID = new Identity("soniccd-pal-fm-v1");
    private static final SmpsPhysicalPolicy WRITES = LegacyCompatibilitySmpsPhysicalPolicy.INSTANCE;

    @Override public Identity identity() { return ID; }
    @Override public SmpsWriteProgram boot() { return WRITES.boot(); }
    @Override public SmpsWriteProgram stopAll() { return WRITES.stopAll(); }
    @Override public SmpsWriteProgram activateMusic(SmpsMusicActivation activation) {
        return WRITES.activateMusic(activation);
    }

    @Override
    public SmpsHardwareFrameBudget.Rate synthesisRate(int sampleRate, int frameRate, boolean palRegion) {
        return SmpsHardwareFrameBudget.atMasterClock(sampleRate, CdReleaseVariant.EUROPE.masterClockHz());
    }
}
