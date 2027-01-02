package com.openggf.mods;

import com.openggf.data.RomIdentity;
import com.openggf.io.ModInputLimits;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record ModAudioManifest(int formatVersion, List<ModAudioTrack> tracks,
                               List<ModAudioSfx> sfx) {
    /** Campaign recordings use their project IDs and play at the recorded volume. */
    public static ModAudioManifest forCampaign(String owner, List<ModAudioTrack> tracks,
                                               Map<String, String> effectPaths) {
        var effects = effectPaths.entrySet().stream()
                .map(e -> new ModAudioSfx(new SfxKey(owner, e.getKey()), e.getValue(), 1.0f)).toList();
        return new ModAudioManifest(1, tracks, effects);
    }

    public ModAudioManifest {
        if (formatVersion != 1 && formatVersion != 2) throw new IllegalArgumentException("formatVersion must be 1 or 2");
        tracks = List.copyOf(Objects.requireNonNull(tracks, "tracks"));
        sfx = List.copyOf(Objects.requireNonNull(sfx, "sfx"));
        if (tracks.size() > ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES
                || sfx.size() > ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES) {
            throw new IllegalArgumentException("Audio manifest exceeds collection limit");
        }
        record CharacterSlot(RomIdentity cartridge, String name, boolean soundTest) {}
        Set<CharacterSlot> slots = new HashSet<>();
        Set<TrackKey> trackKeys = new HashSet<>();
        for (ModAudioTrack track : tracks) {
            if (formatVersion == 1 && track.isSmpsPackage()) throw new IllegalArgumentException("SMPS packages require formatVersion 2");
            if (!trackKeys.add(track.key())) throw new IllegalArgumentException("Duplicate track id: " + track.key());
            for (String name : track.titleFor()) {
                if (!slots.add(new CharacterSlot(track.forRom(), name, false))) {
                    throw new IllegalArgumentException("Duplicate title music for " + name + " on " + track.forRom());
                }
            }
            for (String name : track.soundTestFor()) {
                if (!slots.add(new CharacterSlot(track.forRom(), name, true))) {
                    throw new IllegalArgumentException("Duplicate Sound Test music for " + name + " on " + track.forRom());
                }
            }
        }
        Set<SfxKey> sfxKeys = new HashSet<>();
        for (ModAudioSfx value : sfx) {
            if (!sfxKeys.add(value.key())) throw new IllegalArgumentException("Duplicate SFX id: " + value.key());
        }
    }
}
