package com.openggf.tests;

import com.openggf.SessionExternalContentView;
import com.openggf.audio.StreamedMusicPort.SfxRef;
import com.openggf.audio.StreamedMusicPort.TrackRef;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModAudioSfx;
import com.openggf.mods.ModAudioTrack;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModSfxRegistry;
import com.openggf.mods.ModTrackRegistry;
import com.openggf.mods.ModType;
import com.openggf.mods.PcmData;
import com.openggf.mods.PreparedAudioSession;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.PreparedSfx;
import com.openggf.mods.PreparedTrack;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.SfxKey;
import com.openggf.mods.TrackKey;
import com.openggf.mods.VersionRange;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;

/** The content a session holds when one enabled Sonic 2 mod brings a song and a sound effect. */
public final class ModMusicFixture {
    public static final TrackRef SONG = new TrackRef("owner", "song");
    public static final SfxRef EFFECT = new SfxRef("owner", "effect");

    private ModMusicFixture() { }

    /** @param overrides stock music IDs the song replaces */
    public static SessionExternalContentView open(int rate, Integer... overrides) {
        var song = new TrackKey(SONG.owner(), SONG.name());
        var effect = new SfxKey(EFFECT.owner(), EFFECT.name());
        var replaced = new java.util.TreeMap<Integer, String>();
        for (Integer id : overrides) replaced.put(id, SONG.name());
        var manifest = new ModManifest(1, SONG.owner(), "Owner", SemanticVersion.parse("1.0.0"),
                List.of("Test"), "A song and an effect", VersionRange.parse("*"), ModType.PATCH,
                "s2", null, List.of(), Map.copyOf(replaced), Map.of(), null, OptionalInt.empty());
        var mod = new ModDescriptor(Path.of("owner.jar"), manifest, "b".repeat(64), false, List.of());
        int loopEnd = rate / 2;
        var tracks = new ModTrackRegistry(List.of(new ModAudioTrack(song, "audio/song.wav", true, 0,
                OptionalLong.of(loopEnd), 1.0f, false)));
        var effects = new ModSfxRegistry(List.of(new ModAudioSfx(effect, "audio/effect.wav", 1.0f, null)));
        var prepared = new PreparedAudioSession(
                List.of(new PreparedTrack(song, tone(rate, loopEnd, 330, 6000), 0, loopEnd, 1.0f, false, "a".repeat(64))),
                List.of(new PreparedSfx(effect, tone(rate, rate / 4, 990, 5000), 1.0f, "c".repeat(64))),
                List.of(), Set.of());
        return SessionExternalContentView.fromPreparedMusic(PreparedModMusic.build(
                new EffectiveModCatalog(List.of(mod)), tracks, effects, prepared, rate, null), "s2");
    }

    private static PcmData tone(int rate, int frames, int hertz, int peak) {
        short[] samples = new short[frames];
        for (int i = 0; i < frames; i++) samples[i] = (short) (peak * Math.sin(2 * Math.PI * hertz * i / rate));
        return PcmData.takeOwnership(rate, 1, samples);
    }
}
