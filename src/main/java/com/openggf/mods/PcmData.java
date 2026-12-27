package com.openggf.mods;

import java.util.Arrays;
import java.util.Objects;

/** Exclusively owned, immutable-shape interleaved signed 16-bit PCM. */
public final class PcmData {
    private final int sampleRate;
    private final int channels;
    private final short[] ownedSamples;

    private PcmData(int sampleRate, int channels, short[] ownedSamples) {
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.ownedSamples = ownedSamples;
    }

    public static PcmData takeOwnership(int rate, int channels, short[] samples) {
        Objects.requireNonNull(samples, "samples");
        if (rate < 8_000 || rate > 192_000) throw new IllegalArgumentException("sample rate must be in 8000..192000");
        if (channels < 1 || channels > 2) throw new IllegalArgumentException("channels must be mono or stereo");
        if (samples.length == 0 || samples.length % channels != 0) {
            throw new IllegalArgumentException("PCM samples must contain complete nonempty frames");
        }
        Math.multiplyExact((long) samples.length, Short.BYTES);
        return new PcmData(rate, channels, samples);
    }

    public int sampleRate() { return sampleRate; }
    public int channels() { return channels; }
    public int sampleCount() { return ownedSamples.length; }
    public short[] copySamples() { return Arrays.copyOf(ownedSamples, ownedSamples.length); }
    short sampleAt(int index) { return ownedSamples[index]; }
    public int frameCount() { return ownedSamples.length / channels; }
    public long byteSize() { return Math.multiplyExact((long) ownedSamples.length, Short.BYTES); }

    /**
     * Builds a short seamless join preview consisting of up to {@code maxLeadFrames} leading into
     * {@code loopEndFrame}, immediately followed by {@code [loopStartFrame, loopEndFrame)} so a
     * creator can audition the exact loop splice from frame 0.
     */
    public PcmData spliceLoopJoin(long loopStartFrame, long loopEndFrame, int maxLeadFrames) {
        int totalFrames = frameCount();
        int start = Math.toIntExact(loopStartFrame);
        int end = Math.toIntExact(loopEndFrame);
        if (start < 0 || end <= start || end > totalFrames) {
            throw new IllegalArgumentException("Loop range must lie within decoded PCM");
        }
        if (maxLeadFrames < 1) {
            throw new IllegalArgumentException("maxLeadFrames must be positive");
        }
        int loopLen = end - start;
        int lead = Math.min(maxLeadFrames, loopLen);
        int outFrames = Math.addExact(lead, loopLen);
        short[] spliced = new short[Math.multiplyExact(outFrames, channels)];
        int leadSrcSample = (end - lead) * channels;
        int leadSamples = lead * channels;
        int loopSrcSample = start * channels;
        int loopSamples = loopLen * channels;
        System.arraycopy(ownedSamples, leadSrcSample, spliced, 0, leadSamples);
        System.arraycopy(ownedSamples, loopSrcSample, spliced, leadSamples, loopSamples);
        return new PcmData(sampleRate, channels, spliced);
    }
}
