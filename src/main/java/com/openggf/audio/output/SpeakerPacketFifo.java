package com.openggf.audio.output;

/**
 * Owner-thread, allocation-free FIFO for final stereo speaker PCM.
 *
 * <p>The queue holds exactly two seconds. When an offer would overflow it,
 * the oldest PCM is discarded until at least one second is free. During
 * playback the sink can also skip stale audio after a stall. Both operations
 * affect only speaker PCM, leaving history and recording taps upstream.</p>
 */
public final class SpeakerPacketFifo {
    private static final int CHANNELS = 2;

    private final int oneSecondFrames;
    private final int capacityFrames;
    private final short[] samples;
    private int readFrame;
    private int queuedFrames;
    private long droppedFrames;

    public SpeakerPacketFifo(int sampleRate) {
        if (sampleRate <= 0) {
            throw new IllegalArgumentException("sampleRate must be positive");
        }
        oneSecondFrames = sampleRate;
        capacityFrames = Math.multiplyExact(sampleRate, 2);
        samples = new short[Math.multiplyExact(capacityFrames, CHANNELS)];
    }

    public void offer(short[] source, int stereoFrames) {
        if (stereoFrames < 0 || stereoFrames * CHANNELS > source.length) {
            throw new IllegalArgumentException("invalid stereo frame count");
        }
        int sourceFrame = 0;
        if (stereoFrames > capacityFrames) {
            int skipped = stereoFrames - capacityFrames;
            sourceFrame = skipped;
            stereoFrames = capacityFrames;
            droppedFrames += queuedFrames + skipped;
            readFrame = 0;
            queuedFrames = 0;
        } else if (capacityFrames - queuedFrames < stereoFrames) {
            int needed = stereoFrames - (capacityFrames - queuedFrames);
            discardOldest(Math.min(queuedFrames, Math.max(oneSecondFrames, needed)));
        }
        int writeFrame = (readFrame + queuedFrames) % capacityFrames;
        copyIntoRing(source, sourceFrame, writeFrame, stereoFrames);
        queuedFrames += stereoFrames;
    }

    /** Join the old head to the retained tail over 2 ms to avoid a hard sample step. */
    void skipWithCrossfade(int frames, boolean playing) {
        if (frames < 0 || frames > queuedFrames) {
            throw new IllegalArgumentException("invalid speaker skip");
        }
        int oldHead = readFrame;
        discardOldest(frames);
        int blend = Math.min(oneSecondFrames / 500, Math.min(frames, queuedFrames));
        for (int i = 0; i < blend; i++) {
            int from = (oldHead + i) % capacityFrames * CHANNELS;
            int to = (readFrame + i) % capacityFrames * CHANNELS;
            for (int channel = 0; channel < CHANNELS; channel++) {
                int before = playing ? samples[from + channel] : 0;
                int after = samples[to + channel];
                samples[to + channel] = (short) (before + (after - before) * i / blend);
            }
        }
    }

    private void discardOldest(int frames) {
        readFrame = (readFrame + frames) % capacityFrames;
        queuedFrames -= frames;
        droppedFrames += frames;
    }

    public int drain(short[] target, int maxStereoFrames) {
        int drained = peek(target, maxStereoFrames);
        discard(drained);
        return drained;
    }

    int peek(short[] target, int maxStereoFrames) {
        if (maxStereoFrames < 0
                || maxStereoFrames * CHANNELS > target.length) {
            throw new IllegalArgumentException("invalid stereo frame count");
        }
        int drained = Math.min(maxStereoFrames, queuedFrames);
        copyFromRing(target, readFrame, drained);
        return drained;
    }

    void discard(int stereoFrames) {
        if (stereoFrames < 0 || stereoFrames > queuedFrames) {
            throw new IllegalArgumentException("invalid stereo discard count");
        }
        readFrame = (readFrame + stereoFrames) % capacityFrames;
        queuedFrames -= stereoFrames;
    }

    public void flush() {
        readFrame = 0;
        queuedFrames = 0;
    }

    public int queuedStereoFrames() {
        return queuedFrames;
    }

    public long droppedStereoFrames() {
        return droppedFrames;
    }

    private void copyIntoRing(
            short[] source, int sourceFrame, int targetFrame, int frames) {
        int first = Math.min(frames, capacityFrames - targetFrame);
        System.arraycopy(source, sourceFrame * CHANNELS, samples,
                targetFrame * CHANNELS, first * CHANNELS);
        int remaining = frames - first;
        if (remaining > 0) {
            System.arraycopy(source, (sourceFrame + first) * CHANNELS,
                    samples, 0, remaining * CHANNELS);
        }
    }

    private void copyFromRing(short[] target, int sourceFrame, int frames) {
        int first = Math.min(frames, capacityFrames - sourceFrame);
        System.arraycopy(samples, sourceFrame * CHANNELS, target, 0,
                first * CHANNELS);
        int remaining = frames - first;
        if (remaining > 0) {
            System.arraycopy(samples, 0, target, first * CHANNELS,
                    remaining * CHANNELS);
        }
    }
}
