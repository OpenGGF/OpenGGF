package com.openggf.audio.presentation;

import java.util.Arrays;
import java.util.Objects;

/**
 * One mono sample with a volume and stereo position its owner can change while it sounds. Every change,
 * including a stop, moves over one output block, so none of them clicks.
 */
public final class PannedSampleVoice {
    private final SampleBackedVoice sample;
    private long[] scratch = new long[0];
    private float left;
    private float right;
    private float wantedLeft;
    private float wantedRight;
    private boolean stopping;
    private boolean finished;

    /** @param volume 0 to 1; @param pan -1 (left) to 1 (right) */
    public PannedSampleVoice(long id, DecodedPcm mono, int outputRate, float volume, float pan) {
        if (Objects.requireNonNull(mono, "mono").channels() != 1) throw new IllegalArgumentException("Mono samples only");
        sample = SampleBackedVoice.oneShot(id, 0, mono, outputRate, 1, 1);
        set(volume, pan);
        left = wantedLeft;
        right = wantedRight;
    }

    /** The nearer side keeps the full volume, as a balance control does. */
    public void set(float volume, float pan) {
        if (stopping) return;
        wantedLeft = volume * Math.min(1, 1 - pan);
        wantedRight = volume * Math.min(1, 1 + pan);
    }

    public void stop() {
        wantedLeft = wantedRight = 0;
        stopping = true;
    }

    public boolean finished() {
        return finished;
    }

    /** Adds one block, with {@code gain} on top of the voice's own volume. */
    public void mixInto(long[] accumulation, int stereoFrames, float gain) {
        if (finished || stereoFrames == 0) return;
        int count = 2 * stereoFrames;
        if (scratch.length < count) scratch = new long[count];
        Arrays.fill(scratch, 0, count, 0);
        sample.mixInto(scratch, stereoFrames);
        float leftStep = (wantedLeft - left) / stereoFrames;
        float rightStep = (wantedRight - right) / stereoFrames;
        for (int i = 0; i < count; i += 2) {
            left += leftStep;
            right += rightStep;
            accumulation[i] += Math.round(scratch[i] * left * gain);
            accumulation[i + 1] += Math.round(scratch[i + 1] * right * gain);
        }
        left = wantedLeft;
        right = wantedRight;
        finished = stopping || sample.isComplete();
    }
}
