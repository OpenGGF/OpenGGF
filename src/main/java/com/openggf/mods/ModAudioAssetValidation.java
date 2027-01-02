package com.openggf.mods;

import com.openggf.io.ModInputLimits;

import java.io.IOException;
import java.util.Objects;

/** Decode and validate a pack's tracks and effects without keeping their PCM. */
public final class ModAudioAssetValidation {
    private final ModInputLimits limits;
    private final ModAudioLaunchBudget budget;

    /** One instance per package. Check the tracks first, then the effects in manifest order. */
    public ModAudioAssetValidation(ModInputLimits limits) {
        this.limits = Objects.requireNonNull(limits, "limits");
        this.budget = new ModAudioLaunchBudget(limits);
    }

    public void checkTrack(ModAudioTrack track, byte[] encoded) throws IOException {
        decodeAndValidate(track, encoded, limits, budget);
        requireLaunchSpace();
    }

    public void checkEffect(String assetPath, byte[] encoded) throws IOException {
        decodeEffect(assetPath, encoded, limits, budget);
        requireLaunchSpace();
    }

    private void requireLaunchSpace() throws IOException {
        if (budget.exceeded()) throw new IOException(budget.advice());
    }

    /** Decodes one bounded source and validates its loop points without retaining PCM. */
    public static long decodeAndValidate(ModAudioTrack track, byte[] encoded,
                                         ModInputLimits limits) throws IOException {
        return decodeAndValidate(track, encoded, limits, new ModAudioLaunchBudget(limits));
    }

    /** Also counts the decoded track towards the mod's launch memory. */
    public static long decodeAndValidate(ModAudioTrack track, byte[] encoded,
                                         ModInputLimits limits,
                                         ModAudioLaunchBudget budget) throws IOException {
        Objects.requireNonNull(encoded, "encoded");
        PcmData decoded = new PcmDecoder().decode(track.assetPath(), encoded,
                Objects.requireNonNull(limits, "limits"));
        budget.add(encoded, decoded);
        validateLoop(track, decoded.frameCount());
        return decoded.frameCount();
    }

    /** Decodes one bounded one-shot source without retaining PCM. */
    public static long decodeAndValidate(ModAudioSfx sfx, byte[] encoded,
                                         ModInputLimits limits) throws IOException {
        return decodeAndValidate(sfx, encoded, limits, new ModAudioLaunchBudget(limits));
    }

    /** Also counts the decoded sound towards the mod's launch memory. */
    public static long decodeAndValidate(ModAudioSfx sfx, byte[] encoded,
                                         ModInputLimits limits,
                                         ModAudioLaunchBudget budget) throws IOException {
        return decodeEffect(Objects.requireNonNull(sfx, "sfx").assetPath(), encoded, limits, budget);
    }

    private static long decodeEffect(String assetPath, byte[] encoded, ModInputLimits limits,
                                     ModAudioLaunchBudget budget) throws IOException {
        Objects.requireNonNull(encoded, "encoded");
        PcmData decoded = new PcmDecoder().decodeSfx(assetPath, encoded,
                Objects.requireNonNull(limits, "limits"));
        budget.add(encoded, decoded);
        return decoded.frameCount();
    }

    public static void validateLoop(ModAudioTrack track, long decodedSourceFrames) throws IOException {
        Objects.requireNonNull(track, "track");
        if (decodedSourceFrames < 0) {
            throw new IllegalArgumentException("decodedSourceFrames must be nonnegative");
        }
        if (!track.loop()) {
            return;
        }
        long end = track.loopEndFrame().orElse(decodedSourceFrames);
        if (track.loopStartFrame() >= end || end > decodedSourceFrames) {
            throw new IOException("Loop metadata exceeds decoded source frames");
        }
    }
}
