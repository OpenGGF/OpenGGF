package com.openggf.mods;

import com.openggf.io.ModInputLimits;
import com.openggf.platform.HexBytes;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Predicts whether one mod's audio fits the memory {@link ModAudioPreparer} allows at launch, for creator
 * tools. The preparer switches the whole mod off when it doesn't, and packaging alone can't show that.
 * Assumes a 48 kHz output device and no other enabled mod with audio. Does not count SMPS packages or
 * the second copy of a sound that plays through the DAC. Add sounds in the manifest's order, tracks first.
 */
public final class ModAudioLaunchBudget {
    private static final int OUTPUT_RATE = 48_000;

    private final long capacity;
    private final PcmResampler resampler = new PcmResampler();
    private final Set<String> seen = new HashSet<>();
    private long prepared;
    private boolean exceeded;

    public ModAudioLaunchBudget(ModInputLimits limits) {
        capacity = Objects.requireNonNull(limits, "limits").maxAudioCacheBytes();
    }

    /** Counts one decoded sound. The same file used twice is prepared once. */
    public void add(byte[] encoded, PcmData pcm) {
        if (!seen.add(sha256(encoded))) return;
        long output = pcm.sampleRate() == OUTPUT_RATE ? pcm.byteSize()
                : resampler.outputFrameCount(pcm.frameCount(), pcm.sampleRate(), OUTPUT_RATE) * pcm.channels() * Short.BYTES;
        long room = capacity - prepared;
        long decoding = 2L * encoded.length + 2 * pcm.byteSize();
        long resampling = pcm.sampleRate() == OUTPUT_RATE ? 0 : encoded.length + pcm.byteSize() + output;
        exceeded |= Math.max(decoding, resampling) > room;
        prepared += output;
    }

    public boolean exceeded() { return exceeded; }

    public String advice() {
        return "The music and sounds take about " + (prepared >> 20) + " MiB once decoded, and OpenGGF allows "
                + (capacity >> 20) + " MiB for all enabled mods, including room to work in. "
                + "It would switch this mod off at launch.";
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexBytes.format(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
