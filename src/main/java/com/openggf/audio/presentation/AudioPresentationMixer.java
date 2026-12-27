package com.openggf.audio.presentation;

import com.openggf.audio.AudioDiagnosticObserverException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

public final class AudioPresentationMixer {
    private final int maxStereoFrames;
    private final long[] accumulation;
    private final long[] voiceScratch;
    private final short[] output;
    private final Consumer<PresentationVoice> failedVoice;
    /* Presentation-only music/SFX balance, 256 = unity. */
    private int musicGain = UNITY_GAIN;
    private int sfxGain = UNITY_GAIN;

    public static final int UNITY_GAIN = 256;

    public AudioPresentationMixer(int maxStereoFrames) {
        this(maxStereoFrames, null);
    }

    public AudioPresentationMixer(int maxStereoFrames, Consumer<PresentationVoice> failedVoice) {
        if (maxStereoFrames < 0 || maxStereoFrames > Integer.MAX_VALUE / 2) {
            throw new IllegalArgumentException("maxStereoFrames must fit an interleaved stereo buffer");
        }
        this.maxStereoFrames = maxStereoFrames;
        int samples = maxStereoFrames * 2;
        accumulation = new long[samples];
        voiceScratch = new long[samples];
        output = new short[samples];
        this.failedVoice = failedVoice;
    }

    /** Scales music and sound-effect PCM voices; {@link #UNITY_GAIN} leaves the mix bit-identical. */
    public void setGains(int musicGain, int sfxGain) {
        this.musicGain = Math.clamp(musicGain, 0, UNITY_GAIN);
        this.sfxGain = Math.clamp(sfxGain, 0, UNITY_GAIN);
    }

    public short[] mix(PresentationVoiceSource voices, int stereoFrames) {
        return mixInternal(voices, stereoFrames, null, 0, false, false);
    }

    /**
     * Seeds the mix with the session's sole physical packet and then mixes
     * only PCM voices. {@code initialOffsetSamples} is an interleaved-sample
     * offset into the session packet.
     */
    public short[] mixPcmVoices(
            PresentationVoiceSource voices,
            int stereoFrames,
            short[] initialPcm,
            int initialOffsetSamples) {
        return mixInternal(voices, stereoFrames,
                Objects.requireNonNull(initialPcm, "initialPcm"),
                initialOffsetSamples, true, false);
    }

    /** Mixes PCM voices directly into an already rendered session chunk. */
    void mixPcmVoicesInPlace(PresentationVoiceSource voices, int stereoFrames, short[] pcm, int offsetSamples) {
        mixInternal(voices, stereoFrames, Objects.requireNonNull(pcm, "pcm"), offsetSamples, true, true);
    }

    private short[] mixInternal(
            PresentationVoiceSource voices,
            int stereoFrames,
            short[] initialPcm,
            int initialOffsetSamples,
            boolean pcmOnly,
            boolean inPlace) {
        if (stereoFrames < 0 || stereoFrames > maxStereoFrames) {
            throw new IllegalArgumentException("stereoFrames outside declared capacity");
        }
        Objects.requireNonNull(voices, "voices");
        int samples = stereoFrames * 2;
        if (initialPcm != null && (initialOffsetSamples < 0
                || initialOffsetSamples + (long) samples > initialPcm.length)) {
            throw new IllegalArgumentException("initial PCM does not contain the requested range");
        }
        int voiceCount = voices.orderedVoiceCount();
        int firstVoice = 0;
        if (initialPcm == null) {
            Arrays.fill(accumulation, 0, samples, 0L);
        } else {
            if (inPlace) {
                while (firstVoice < voiceCount && !(voices.orderedVoiceAt(firstVoice) instanceof PcmPresentationVoice)) {
                    firstVoice++;
                }
                if (firstVoice == voiceCount) {
                    return initialPcm;
                }
            }
            for (int sample = 0; sample < samples; sample++) {
                accumulation[sample] =
                        initialPcm[initialOffsetSamples + sample];
            }
        }

        for (int voiceIndex = firstVoice; voiceIndex < voiceCount; voiceIndex++) {
            PresentationVoice voice = voices.orderedVoiceAt(voiceIndex);
            if (pcmOnly && !(voice instanceof PcmPresentationVoice)) {
                continue;
            }
            Arrays.fill(voiceScratch, 0, samples, 0L);
            try {
                voice.mixInto(voiceScratch, stereoFrames);
            } catch (RuntimeException failure) {
                AudioDiagnosticObserverException.rethrowIfPresent(failure);
                // Staging can swap the registry, so report to the source being traversed.
                if (failedVoice == null) voices.onVoiceFailure(voice);
                else failedVoice.accept(voice);
                continue;
            }
            int gain = voice.music() ? musicGain : sfxGain;
            if (gain == UNITY_GAIN) {
                for (int sample = 0; sample < samples; sample++) {
                    accumulation[sample] += voiceScratch[sample];
                }
            } else {
                for (int sample = 0; sample < samples; sample++) {
                    accumulation[sample] += (voiceScratch[sample] * gain) >> 8;
                }
            }
        }

        short[] destination = inPlace ? initialPcm : output;
        int destinationOffset = inPlace ? initialOffsetSamples : 0;
        for (int sample = 0; sample < samples; sample++) {
            destination[destinationOffset + sample] = saturate(accumulation[sample]);
        }
        return destination;
    }

    public int maxStereoFrames() {
        return maxStereoFrames;
    }

    private static short saturate(long sample) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample));
    }
}
