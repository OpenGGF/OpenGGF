package com.openggf.mods;

import com.openggf.ModStreamedMusicPort;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class TestModStreamedMusicPort {
    @Test
    void pastMusicReplacementPausesAndResumesAtTheSameSample() {
        int past = CdSubCpuAudio.commandId("SCMD_PASTMUS");
        var profile = new SonicCdAudioProfile(() -> null);
        try (var port = fixture("scd", past, false, player -> { }).port()) {
            assertTrue(profile.routeMusicRequest(past, port));
            port.playStockOverride(past);
            assertEquals(1, port.mixInto(new short[2], 1));
            assertFalse(profile.routeMusicRequest(CdSubCpuAudio.commandId("SCMD_PAUSEPCM"), port));
            short[] paused = new short[2];
            port.mixInto(paused, 1);
            assertArrayEquals(new short[2], paused);
            assertFalse(profile.routeMusicRequest(CdSubCpuAudio.commandId("SCMD_UNPAUSEPCM"), port));
            short[] resumed = new short[2];
            assertEquals(1, port.mixInto(resumed, 1));
            assertArrayEquals(new short[] {2, 2}, resumed);
        }
    }

    @Test
    void resolvesOnlyThePortsGameAndDelegatesPresentationControls() {
        Fixture fixture = fixture("s1", 12, false, player -> { });
        try (ModStreamedMusicPort port = fixture.port()) {
            assertEquals(8_000, port.outputRate());
            assertFalse(port.hasStockOverride(11));
            assertTrue(port.hasStockOverride(12));
            assertFalse(port.hasSource(), "availability queries must not mutate playback");
            port.playStockOverride(12);
            assertTrue(port.hasSource());
            assertEquals(1, port.mixInto(new short[2], 1));
            port.pause(StreamedMusicPort.PAUSE_JINGLE);
            assertEquals(0, port.mixInto(new short[2], 1));
            port.resume(StreamedMusicPort.PAUSE_JINGLE);
            port.fadeOut(2, 0);
            port.advanceFade();
            assertEquals(0.5f, port.captureState().orElseThrow().fade().gain());
            port.stop();
            assertFalse(port.hasSource());
        }
    }

    @Test
    void mapsSnapshotsAtTheBoundaryAndUnavailableRestoreIsAtomic() {
        Fixture fixture = fixture("s2", 7, true, player -> { });
        try (ModStreamedMusicPort port = fixture.port()) {
            assertTrue(port.hasStockOverride(7));
            port.playStockOverride(7);
            port.mixInto(new short[4], 2);
            port.fadeIn(4, 0);
            port.advanceFade();
            port.pause(StreamedMusicPort.PAUSE_REWIND);
            port.setSpeedMultiplier(2);
            StreamedMusicPort.State state = port.captureState().orElseThrow();
            assertEquals(new StreamedMusicPort.TrackRef("owner", "music"), state.track());
            assertEquals(new StreamedMusicPort.FadeState(0.25f, 3, 0, 0, 0.25f), state.fade());
            assertEquals(1.25, state.rate());

            port.stop();
            assertTrue(port.restoreState(state));
            assertEquals(state, port.captureState().orElseThrow());

            StreamedMusicPort.State missing = new StreamedMusicPort.State(
                    new StreamedMusicPort.TrackRef("owner", "missing"), 7, 0, 0,
                    StreamedMusicPort.FadeState.idle(), 1.0);
            assertFalse(port.restoreState(missing));
            assertEquals(state, port.captureState().orElseThrow(), "failed restore must not mutate playback");
        }
    }

    @Test
    void directNamespacedPlaybackUsesTheWholeKeyAndMissingKeyDoesNotFallBack() {
        Fixture fixture = fixture("s2", 7, false, player -> { });
        try (ModStreamedMusicPort port = fixture.port()) {
            assertTrue(port.hasTrack(new StreamedMusicPort.TrackRef("owner", "music")));
            assertFalse(port.hasTrack(new StreamedMusicPort.TrackRef("other", "music")));

            port.playTrack(new StreamedMusicPort.TrackRef("owner", "music"));
            StreamedMusicPort.State keyedState = port.captureState().orElseThrow();
            assertEquals(new StreamedMusicPort.TrackRef("owner", "music"), keyedState.track());
            assertEquals(-1, keyedState.logicalMusicId(),
                    "namespaced playback must not allocate or borrow a stock music id");
            port.stop();
            assertTrue(port.restoreState(keyedState));
            assertEquals(keyedState, port.captureState().orElseThrow());
            assertThrows(IllegalArgumentException.class,
                    () -> port.playTrack(new StreamedMusicPort.TrackRef("other", "music")));
            assertEquals(new StreamedMusicPort.TrackRef("owner", "music"),
                    port.captureState().orElseThrow().track(),
                    "a missing key must leave current playback unchanged");
        }
    }

    @Test
    void directPlaybackIsolatesTwoOwnersUsingTheSameLocalName() {
        PreparedTrack first = prepared("first", "shared", (short) 1);
        PreparedTrack second = prepared("second", "shared", (short) 2);
        List<ModDescriptor> descriptors = List.of(descriptor("first", "s2"), descriptor("second", "s2"));
        ModTrackRegistry registry = new ModTrackRegistry(List.of(
                audioTrack(first.key()), audioTrack(second.key())));
        PreparedAudioSession session = new PreparedAudioSession(
                List.of(first, second), List.of(), Set.of(), () -> { });
        PreparedModMusic music = PreparedModMusic.build(
                new EffectiveModCatalog(descriptors), registry, session, 8_000);

        try (ModStreamedMusicPort port = new ModStreamedMusicPort(
                music, new StreamedMusicPlayer(8_000), "s2")) {
            port.playTrack(new StreamedMusicPort.TrackRef("first", "shared"));
            assertEquals("first", port.captureState().orElseThrow().track().owner());
            port.playTrack(new StreamedMusicPort.TrackRef("second", "shared"));
            assertEquals("second", port.captureState().orElseThrow().track().owner());
        }
    }

    @Test
    void standaloneViewExposesOnlyItsOwnersPreparedTracksAndSfx() {
        PreparedTrack firstTrack = prepared("first", "shared", (short) 1);
        PreparedTrack secondTrack = prepared("second", "shared", (short) 2);
        PreparedSfx firstSfx = new PreparedSfx(new SfxKey("first", "hit"),
                PcmData.takeOwnership(8_000, 1, new short[] { 2_000 }), 0.5f, "c".repeat(64));
        PreparedSfx secondSfx = new PreparedSfx(new SfxKey("second", "hit"),
                PcmData.takeOwnership(8_000, 1, new short[] { 9_000 }), 1, "d".repeat(64));
        List<ModDescriptor> descriptors = List.of(
                standaloneDescriptor("first"), standaloneDescriptor("second"));
        ModTrackRegistry tracks = new ModTrackRegistry(List.of(
                audioTrack(firstTrack.key()), audioTrack(secondTrack.key())));
        ModSfxRegistry sfx = new ModSfxRegistry(List.of(
                new ModAudioSfx(firstSfx.key(), "audio/hit.wav", 0.5f),
                new ModAudioSfx(secondSfx.key(), "audio/hit.wav", 1)));
        PreparedAudioSession session = new PreparedAudioSession(
                List.of(firstTrack, secondTrack), List.of(firstSfx, secondSfx), List.of(), Set.of());
        PreparedModMusic music = PreparedModMusic.build(new EffectiveModCatalog(descriptors),
                tracks, sfx, session, 8_000, "first");

        try (ModStreamedMusicPort port = new ModStreamedMusicPort(
                music, new StreamedMusicPlayer(8_000), "first")) {
            assertTrue(port.hasTrack(new StreamedMusicPort.TrackRef("first", "shared")));
            assertFalse(port.hasTrack(new StreamedMusicPort.TrackRef("second", "shared")));
            assertTrue(port.hasSfx(new StreamedMusicPort.SfxRef("first", "hit")));
            assertFalse(port.hasSfx(new StreamedMusicPort.SfxRef("second", "hit")));
            try (StreamedMusicPort.OneShot cursor = port.openSfx(
                    new StreamedMusicPort.SfxRef("first", "hit"))) {
                short[] output = new short[2];
                cursor.mixInto(output, 1);
                assertArrayEquals(new short[] { 1_000, 1_000 }, output);
                assertTrue(cursor.complete());
            }
        }
    }

    @Test
    void closeClosesPlayerBeforeReleasingOwnedPreparedMusicExactlyOnce() {
        AtomicInteger releases = new AtomicInteger();
        AtomicBoolean playerWasClosedAtRelease = new AtomicBoolean();
        Fixture fixture = fixture("s3k", 3, false, player -> {
            releases.incrementAndGet();
            playerWasClosedAtRelease.set(player.closed());
        });

        fixture.port().close();
        fixture.port().close();

        assertTrue(fixture.player().closed());
        assertTrue(fixture.music().isClosed());
        assertTrue(playerWasClosedAtRelease.get());
        assertEquals(1, releases.get());
    }

    private static Fixture fixture(String gameCode, int musicId, boolean tempoEffects,
                                   Consumer<StreamedMusicPlayer> release) {
        PreparedTrack track = new PreparedTrack(new TrackKey("owner", "music"),
                PcmData.takeOwnership(8_000, 1, new short[] {1, 2, 3, 4}),
                0, 0, 1.0f, tempoEffects, "a".repeat(64));
        ModManifest manifest = new ModManifest(1, "owner", "owner", SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Description", VersionRange.parse("*"), ModType.PATCH, gameCode,
                null, List.of(), Map.of(musicId, "music"), Map.of(), null, OptionalInt.empty());
        ModDescriptor descriptor = new ModDescriptor(Path.of("owner.jar"), manifest,
                "b".repeat(64), false, List.of());
        ModTrackRegistry registry = new ModTrackRegistry(List.of(new ModAudioTrack(track.key(),
                "audio/music.wav", false, 0, java.util.OptionalLong.empty(), 1.0f, tempoEffects)));
        StreamedMusicPlayer player = new StreamedMusicPlayer(8_000);
        PreparedAudioSession session = new PreparedAudioSession(
                List.of(track), List.of(), Set.of(), () -> release.accept(player));
        PreparedModMusic music = PreparedModMusic.build(new EffectiveModCatalog(List.of(descriptor)),
                registry, session, 8_000);
        return new Fixture(music, player, new ModStreamedMusicPort(music, player, gameCode));
    }

    private static PreparedTrack prepared(String owner, String name, short sample) {
        return new PreparedTrack(new TrackKey(owner, name),
                PcmData.takeOwnership(8_000, 1, new short[] {sample, sample}),
                0, 0, 1.0f, false, "a".repeat(64));
    }

    private static ModDescriptor descriptor(String owner, String gameCode) {
        ModManifest manifest = new ModManifest(1, owner, owner, SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Description", VersionRange.parse("*"), ModType.PATCH, gameCode,
                null, List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(Path.of(owner + ".jar"), manifest,
                "b".repeat(64), false, List.of());
    }

    private static ModDescriptor standaloneDescriptor(String owner) {
        ModManifest manifest = new ModManifest(1, owner, owner, SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Description", VersionRange.parse("*"), ModType.STANDALONE, null,
                null, List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(Path.of(owner + ".jar"), manifest,
                "b".repeat(64), false, List.of());
    }

    private static ModAudioTrack audioTrack(TrackKey key) {
        return new ModAudioTrack(key, "audio/" + key.modId() + ".wav", false,
                0, java.util.OptionalLong.empty(), 1.0f, false);
    }

    private record Fixture(PreparedModMusic music, StreamedMusicPlayer player,
                           ModStreamedMusicPort port) { }
}
