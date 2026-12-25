package com.openggf.mods;

import com.openggf.data.RomIdentity;
import com.openggf.game.ModKeySyntax;
import com.openggf.io.ModInputLimits;

import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;

public record ModAudioTrack(TrackKey key, String assetPath, boolean loop,
                            long loopStartFrame, OptionalLong loopEndFrame, float gain,
                            boolean tempoEffects, String smpsPackage, RomIdentity forRom,
                            List<String> titleFor, List<String> soundTestFor) {
    public ModAudioTrack(TrackKey key, String assetPath, boolean loop, long loopStartFrame,
                         OptionalLong loopEndFrame, float gain, boolean tempoEffects, String smpsPackage) {
        this(key, assetPath, loop, loopStartFrame, loopEndFrame, gain, tempoEffects,
                smpsPackage, null, List.of(), List.of());
    }

    public ModAudioTrack(TrackKey key, String assetPath, boolean loop, long loopStartFrame,
                         OptionalLong loopEndFrame, float gain, boolean tempoEffects) {
        this(key, assetPath, loop, loopStartFrame, loopEndFrame, gain, tempoEffects, null);
    }

    public boolean isSmpsPackage() {
        return smpsPackage != null;
    }

    /** A multi-game patch must opt each package into one cartridge. The package
     * reader still checks its driver against a single, concrete game. */
    String packageDriver(String baseGame) {
        if (forRom == null) return baseGame;
        String driver = switch (forRom) {
            case S1 -> "s1";
            case S2 -> "s2";
            case S3, SK, S3K -> "s3k";
            default -> throw new IllegalArgumentException("Unsupported SMPS cartridge " + forRom);
        };
        return "any".equals(baseGame) || driver.equals(baseGame) ? driver : null;
    }

    private static List<String> characterNames(String owner, List<String> names) {
        if (names.size() > ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES) {
            throw new IllegalArgumentException("Too many character bindings");
        }
        var localNames = List.copyOf(names);
        for (String name : localNames) ModKeySyntax.requireOwnedKey(owner, name);
        return localNames;
    }

    public ModAudioTrack {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(loopEndFrame, "loopEndFrame");
        titleFor = characterNames(key.modId(), titleFor);
        soundTestFor = characterNames(key.modId(), soundTestFor);
        if (forRom == null && (!titleFor.isEmpty() || !soundTestFor.isEmpty())) {
            throw new IllegalArgumentException("Character music requires forRom");
        }
        if (forRom != null && (smpsPackage == null || forRom == RomIdentity.KIS2 || forRom == RomIdentity.KIS2_CHIP)) {
            throw new IllegalArgumentException("forRom requires an S1, S2, S3, SK or S3K SMPS package");
        }
        if (smpsPackage == null) {
            ModAudioValidation.requireAudioPath(assetPath);
        } else {
            ModAudioValidation.requirePackagePath(smpsPackage,
                    ModInputLimits.DEFAULT_MAX_ENTRY_NAME_BYTES);
            if (assetPath != null || loop || loopStartFrame != 0 || loopEndFrame.isPresent()) {
                throw new IllegalArgumentException("SMPS packages cannot declare streamed fields");
            }
        }
        ModAudioValidation.requireGain(gain);
        if (loopStartFrame < 0) throw new IllegalArgumentException("loopStartFrame must be nonnegative");
        if (!loop && (loopStartFrame != 0 || loopEndFrame.isPresent())) {
            throw new IllegalArgumentException("Non-looping tracks require start 0 and absent end");
        }
        if (loop && loopEndFrame.isPresent() && loopEndFrame.getAsLong() <= loopStartFrame) {
            throw new IllegalArgumentException("loopEndFrame must exceed loopStartFrame");
        }
    }
}
