package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.AudioLogicalSnapshot;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.audio.synth.FastYm2612Chip;
import com.openggf.audio.synth.NativeCompatiblePcmOutput;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.PhysicalImage;
import com.openggf.data.Rom;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static com.openggf.audio.AudioTestSupport.installAudio;
import static com.openggf.audio.AudioTestSupport.rulesFor;
import static com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile.*;
import static org.junit.jupiter.api.Assertions.*;

/** ROM-backed production no-device audio coverage. */
@RequiresRom(SonicGame.SONIC_3K)
class TestSonic3kCartridgeAudio {
    private AudioManager audio;
    private final Map<Sonic3kAudioResourceProfile, Rom> roms = new EnumMap<>(Sonic3kAudioResourceProfile.class);
    private final Map<Sonic3kAudioResourceProfile, Sonic3kAudioProfile> profiles =
            new EnumMap<>(Sonic3kAudioResourceProfile.class);

    @BeforeEach
    void installNoDeviceCapture() throws Exception {
        TestEnvironment.resetAll();
        GameServices.configuration().setSessionOverride(SonicConfiguration.AUDIO_FM_CORE, "accurate");
        var image = PhysicalImage.probe(RomTestUtils.ensureSonic3kRomAvailable().toPath());
        var catalogue = new RomImageCatalogue(List.of(image), Map.of(), false);
        for (var identity : List.of(RomIdentity.S3, RomIdentity.SK, RomIdentity.S3K)) {
            var resource = fromLogicalRom(identity);
            Rom rom = Rom.fromReader(catalogue.open(identity), "original " + identity + " view");
            assertSame(resource, fromRom(rom));
            roms.put(resource, rom);
            profiles.put(resource, new Sonic3kAudioProfile(resource));
        }
        audio = AudioManager.getInstance();
        audio.resetState();
        audio.setBackend(new NullAudioBackend());
        audio.setNativeCompatiblePcmCapture(NativeCompatiblePcmOutput.Config.withFilter(
                NativeCompatiblePcmOutput.Filter.THREE_BAND));
    }

    @AfterEach
    void close() {
        if (audio != null) {
            audio.resetState();
            audio.setNativeCompatiblePcmCapture(null);
        }
        GameServices.configuration().clearSessionOverrides();
        roms.values().forEach(Rom::close);
    }

    static Stream<Arguments> songs() {
        return Stream.of(
                Arguments.of(SONIC_3, 0x25), Arguments.of(SONIC_3, 0x2D),
                Arguments.of(SONIC_3, 0x20), Arguments.of(SONIC_3, 0x21),
                Arguments.of(SONIC_3, 0x22), Arguments.of(SONIC_3, 0x23), Arguments.of(SONIC_3, 0x24),
                Arguments.of(SONIC_KNUCKLES, 0x25), Arguments.of(SONIC_KNUCKLES, 0x1F),
                Arguments.of(SONIC_KNUCKLES, 0x0F), Arguments.of(SONIC_KNUCKLES, 0x10),
                Arguments.of(LOCKED_ON, 0x01));
    }

    @Test
    void fastCoreAngelIslandMusicAndDacDrumsMatchBaselinePresentationPcm() throws Exception {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.REGION, "NTSC");
        config.setSessionOverride(SonicConfiguration.AUDIO_FM_CORE, "fast");
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        audio.setNativeCompatiblePcmCapture(null);
        audio.setBackend(new HeadlessSmpsAudioBackend(config, GameServices.profiler(), audio, audio));
        install(LOCKED_ON);

        class MusicWrites implements ChipWriteObserver {
            int dacBytes;
            int psgWrites;

            @Override public void onYm2612Write(int port, int register, int value) {}
            @Override public void onPsgWrite(int value) { psgWrites++; }
            @Override public boolean observesPhysicalWrites() { return true; }

            @Override
            public void onYm2612BusWrite(long cycle, int busPort, int value, PhysicalWriteOrigin origin) {
                if (busPort == 1 && origin == PhysicalWriteOrigin.DAC_STREAM) {
                    dacBytes++;
                }
            }
        }
        MusicWrites writes = new MusicWrites();
        audio.setChipWriteObserver(writes);

        int song = LOCKED_ON.musicId(Sonic3kMusic.AIZ1.id);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (LiveCaptureAudioHandle capture = audio.attachShadowCaptureForTesting(60)) {
            short[] packet = new short[capture.maxStereoFramesPerPacket() * 2];
            audio.playMusic(song);
            for (int frame = 0; frame < 96; frame++) {
                present(1);
                int frames = capture.drainPresentationFrame(packet);
                assertEquals(800, frames, "48 kHz presentation packet " + frame);
                for (int sample = 0; sample < frames * 2; sample++) {
                    digest.update((byte) packet[sample]);
                    digest.update((byte) (packet[sample] >>> 8));
                }
            }
        } finally {
            audio.setChipWriteObserver(null);
        }
        var presentation = audio.captureLogicalSnapshot().presentation();
        assertEquals(song, presentation.activeMusic().musicId());
        assertInstanceOf(FastYm2612Chip.Snapshot.class, presentation.smpsSession().physical().synth().ym());
        assertTrue(writes.dacBytes > 0, "the song must actually stream drum bytes");
        assertTrue(writes.psgWrites > 0, "the song must drive the PSG");
        // SHA-256 of interleaved little-endian shorts from base 3f42f5a5b2.
        assertEquals("a50efa3950fff9df9099f5b0e151dcf7b0a5fa791cc16896be39c3ae76c5bac7",
                HexFormat.of().formatHex(digest.digest()));
    }

    @ParameterizedTest(name = "{0} native song {1}")
    @MethodSource("songs")
    void requiredSongsProduceSoundThroughTheProductionLoaderAndSynthesizer(
            Sonic3kAudioResourceProfile resources, int nativeId) {
        install(resources);
        int id = resources.musicId(nativeId);
        if (resources == SONIC_3 && nativeId == 0x25) audio.playMusicMailboxNativeRequest(nativeId);
        else audio.playMusic(id);
        present(36);
        assertEquals(id, audio.captureLogicalSnapshot().presentation().activeMusic().musicId());
        assertSounds(drain(), resources + " music " + Integer.toHexString(nativeId));
        assertEquals(1, audio.nativeCompatiblePcmSessions(), "one real synthesis session served the sound");
    }

    static Stream<Sonic3kSfx> competitionEffects() {
        return Stream.of(Sonic3kSfx.JUMP, Sonic3kSfx.RING_RIGHT, Sonic3kSfx.SKID,
                Sonic3kSfx.SPRING, Sonic3kSfx.RING_LOSS, Sonic3kSfx.SMALL_BUMPERS,
                Sonic3kSfx.STARPOST, Sonic3kSfx.GOAL, Sonic3kSfx.LAUNCH_READY,
                Sonic3kSfx.LAUNCH_GO, Sonic3kSfx.SWITCH, Sonic3kSfx.ERROR);
    }

    @ParameterizedTest
    @MethodSource("competitionEffects")
    void ordinaryCompetitionPlayerItemMenuAndResultsEffectsProduceSound(Sonic3kSfx effect) {
        install(SONIC_3);
        // zPlaySound_CheckRing (Sound/Z80 Sound Driver.asm:1919-1929)
        // alternates raw $33 requests; the reset speaker selects $34 first.
        int admittedId = effect == Sonic3kSfx.RING_RIGHT ? Sonic3kSfx.RING_LEFT.id : effect.id;
        assertTrue(audio.captureLogicalSnapshot().ringLeft());
        assertTrue(audio.playSfx(effect.id));
        present(1);
        assertTrue(audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                .anyMatch(entry -> entry.sfx() && entry.source().id() == admittedId),
                "the real original-S3 SFX program was admitted");
        assertEquals(effect != Sonic3kSfx.RING_RIGHT, audio.captureLogicalSnapshot().ringLeft());
        present(29);
        assertSounds(drain(), "original S3 " + effect);
    }

    @ParameterizedTest
    @EnumSource(Sonic3kAudioResourceProfile.class)
    void sameSourceReinstallationAndRestoreKeepAudibleForwardReplayExact(
            Sonic3kAudioResourceProfile resources) {
        install(resources);
        audio.playMusic(resources.musicId(resources == SONIC_3 ? 0x20 : 0x0F));
        present(20);
        drain();
        AudioLogicalSnapshot before = audio.captureLogicalSnapshot();
        audio.setRom(roms.get(resources));
        installAudio(audio, profiles.get(resources));
        present(16);
        short[] expected = drain();
        assertSounds(expected, "restore reference " + resources);
        audio.restoreLogicalSnapshot(before);
        present(16);
        assertArrayEquals(expected, drain(), "resource and chip state survive same-source entry/restore");
        audio.restoreLogicalSnapshot(before);
        present(1);
        drain();
        present(16);
        assertFalse(Arrays.equals(expected, drain()), "one-frame-shifted output rejects a vacuous equality");
        assertEquals(1, audio.nativeCompatiblePcmSessions(), "the retained source kept its synthesis owner");
    }

    @Test
    void originalS3ExtraLifeUsesTheNamespacedOverrideAndRestoresItsArenaMusic() {
        install(SONIC_3);
        audio.playMusic(0x120);
        present(20);
        drain();
        audio.playMusic(profiles.get(SONIC_3).getExtraLifeMusicId());
        present(1);
        var overridden = audio.captureLogicalSnapshot().presentation();
        assertEquals(0x12A, overridden.activeMusic().musicId());
        assertEquals(0x120, overridden.overrideStack().getFirst().musicId());
        present(30);
        assertSounds(drain(), "original S3 one-up override");
        int remaining = 240;
        while (audio.captureLogicalSnapshot().presentation().activeMusic().musicId() == 0x12A
                && remaining-- > 0) {
            present(1);
            drain();
        }
        assertTrue(remaining > 0, "the native one-up program must complete");
        assertEquals(0x120, audio.captureLogicalSnapshot().presentation().activeMusic().musicId());
        assertTrue(audio.captureLogicalSnapshot().presentation().overrideStack().isEmpty());
    }

    @Test
    void originalSkThenS3ThenSkBootsInOneJvmCannotReuseTheWrongCartridge() {
        short[][] output = new short[3][];
        Sonic3kAudioResourceProfile[] visits = {SONIC_KNUCKLES, SONIC_3, SONIC_KNUCKLES};
        for (int i = 0; i < visits.length; i++) {
            install(visits[i]);
            audio.playMusic(visits[i].musicId(0x25));
            present(36);
            output[i] = drain();
            assertSounds(output[i], "reused boot " + visits[i]);
            assertSame(profiles.get(visits[i]), audio.getAudioProfile());
            assertEquals(visits[i].musicId(0x25),
                    audio.captureLogicalSnapshot().presentation().activeMusic().musicId());
        }
        assertFalse(Arrays.equals(output[0], output[1]), "the cartridges have distinct title arrangements");
        assertArrayEquals(output[0], output[2], "returning to S&K reloads its original resources and fresh device");
    }

    @Test
    void originalS3PalPresentationRunsTheRetailDriverReload() {
        installPalSynthesis();
        var initial = audio.shadowSmpsDriverSnapshotForTesting();
        assertEquals(SmpsSequencer.Region.PAL, initial.region());
        assertEquals(5, initial.palUpdateCounter());

        audio.playMusic(SONIC_3.musicId(0x02));
        int firstRepeat = 0;
        int previousCount = initial.palUpdateCounter();
        for (int service = 1; service <= 36; service++) {
            present(1);
            int count = audio.shadowSmpsDriverSnapshotForTesting().palUpdateCounter();
            if (previousCount == 0) {
                assertEquals(5, count, "retail Sonic 3 reloads 6 and decrements on the repeat");
                if (firstRepeat != 0) {
                    assertEquals(6, service - firstRepeat);
                    return;
                }
                firstRepeat = service;
            }
            previousCount = count;
        }
        fail("the ROM-backed song did not reach two PAL repeats");
    }

    @Test
    void originalS3ChantCompletionAndRewindDiscardMailboxRequests() {
        startChantWithRequests(SONIC_3);
        AudioLogicalSnapshot duringChant = audio.captureLogicalSnapshot();
        int frames = presentThroughChantExit();
        short[] reference = drain(131_072);
        assertSounds(reference, "original S3 SEGA chant");
        var afterChant = audio.captureLogicalSnapshot();
        var afterService = afterChant.presentation().smpsLogical().sequencers();

        audio.restoreLogicalSnapshot(duringChant);
        assertEquals(frames, presentThroughChantExit());
        assertArrayEquals(reference, drain(131_072));
        assertEquals(afterService.stream().map(entry -> entry.source().id()).toList(),
                audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                        .map(entry -> entry.source().id()).toList());

        assertNull(afterChant.presentation().activeMusic(), "neither music request survives the chant");
        assertTrue(afterService.isEmpty(), "neither SFX request survives the chant");
        assertFreshRequestsPlay(SONIC_3);
    }

    @ParameterizedTest
    @EnumSource(value = Sonic3kAudioResourceProfile.class, names = {"SONIC_KNUCKLES", "LOCKED_ON"})
    void segaChantStopsActiveMusicAndSfxOnEntry(Sonic3kAudioResourceProfile resources) {
        install(resources);
        startActiveMusicAndSfx(resources);
        audio.playMusic(Sonic3kSmpsConstants.CMD_SEGA);
        present(1);
        assertChantHasStoppedActiveSound();
        presentThroughChantExit();
        var afterChant = audio.captureLogicalSnapshot().presentation();
        assertNull(afterChant.activeMusic(), "the interrupted music does not resume after the chant");
        assertTrue(afterChant.smpsLogical().sequencers().isEmpty(),
                "the interrupted sequencers do not resume after the chant");
    }

    @Test
    void originalS3ChantExitClearsTheRawStopButSkRetainsIt() {
        for (var resources : List.of(SONIC_KNUCKLES, LOCKED_ON, SONIC_3)) {
            startChantWithRequests(resources);
            audio.playMusic(Sonic3kSmpsConstants.CMD_STOP_SEGA);
            present(1);
            var afterStop = audio.captureLogicalSnapshot().presentation();
            assertNull(afterStop.smpsSession().segaPcmTransport(), "FE exits the chant");
            if (resources == SONIC_3) {
                // Fresh input reaches the first service. The FE byte has been cleared.
                assertAll(
                        () -> assertNull(afterStop.activeMusic(), "neither music request survives FE"),
                        () -> assertTrue(afterStop.smpsLogical().sequencers().isEmpty(), "FE discards the SFX slots"),
                        () -> assertFreshRequestsPlay(resources));
                startChantWithRequests(resources);
                audio.playMusic(Sonic3kSmpsConstants.CMD_STOP_SEGA);
                audio.playMusic(resources.musicId(0x04));
                present(1);
                assertNotNull(audio.captureLogicalSnapshot().presentation().smpsSession().segaPcmTransport(),
                        "a newer write can replace FE before the next presentation step");
            } else {
                present(1);
                assertNull(audio.captureLogicalSnapshot().presentation().activeMusic(),
                        "the retained FE dispatches a global stop on the first unmasked service");
            }
        }
    }

    @Test
    void originalS3EntryTransferDiffersFromSkCompletion() {
        for (var resources : List.of(SONIC_KNUCKLES, LOCKED_ON, SONIC_3)) {
            install(resources);
            int musicId = resources.musicId(resources == SONIC_KNUCKLES ? 0x0F : 0x02);
            if (resources == SONIC_3) {
                startActiveMusicAndSfx(resources);
                audio.playMusic(musicId);
                audio.playSfx(Sonic3kSfx.SPRING.id);
            }
            audio.playMusic(Sonic3kSmpsConstants.CMD_SEGA);
            present(1);
            if (resources == SONIC_3) {
                assertChantHasStoppedActiveSound();
            } else {
                audio.playMusic(musicId);
                audio.playSfx(Sonic3kSfx.JUMP.id);
            }
            presentThroughChantExit();
            var afterService = audio.captureLogicalSnapshot().presentation();
            if (resources == SONIC_3) {
                assertNull(afterService.activeMusic(), "SEGA entry transfer consumes the incoming music");
                assertTrue(afterService.smpsLogical().sequencers().isEmpty(),
                        "the copied SFX slot is never dispatched");
            } else {
                assertNotNull(afterService.activeMusic(), "the control's original song reaches service");
                assertEquals(musicId, afterService.activeMusic().musicId());
                assertTrue(afterService.smpsLogical().sequencers().stream()
                        .anyMatch(entry -> entry.sfx() && entry.source().id() == Sonic3kSfx.JUMP.id));
            }
        }
    }

    private void startActiveMusicAndSfx(Sonic3kAudioResourceProfile resources) {
        int musicId = resources.musicId(resources == SONIC_3 ? 0x20 : 0x0F);
        audio.playMusic(musicId);
        present(4);
        assertTrue(audio.playSfx(Sonic3kSfx.JUMP.id));
        present(1);
        var playing = audio.captureLogicalSnapshot().presentation();
        assertNotNull(playing.activeMusic(), "the music was active before the chant");
        assertEquals(musicId, playing.activeMusic().musicId());
        assertTrue(playing.smpsLogical().sequencers().stream()
                .anyMatch(entry -> entry.sfx() && entry.source().id() == Sonic3kSfx.JUMP.id),
                "the jump sequencer was active before the chant");
    }

    private void assertChantHasStoppedActiveSound() {
        var chanting = audio.captureLogicalSnapshot().presentation();
        assertNotNull(chanting.smpsSession().segaPcmTransport(), "the chant actually started");
        assertAll(
                () -> assertNull(chanting.activeMusic(), "entry stops the active music"),
                () -> assertTrue(chanting.smpsLogical().sequencers().isEmpty(),
                        "entry stops the music and SFX sequencers"));
    }

    private void startChantWithRequests(Sonic3kAudioResourceProfile resources) {
        install(resources);
        audio.playMusic(resources.musicId(resources == SONIC_KNUCKLES ? 0x0F : 0x02));
        assertTrue(audio.playSfx(Sonic3kSfx.JUMP.id));
        audio.playMusic(Sonic3kSmpsConstants.CMD_SEGA);
        present(1);
        assertNotNull(audio.captureLogicalSnapshot().presentation().smpsSession().segaPcmTransport());
        audio.playMusic(resources.musicId(resources == SONIC_KNUCKLES ? 0x10 : 0x03));
        assertTrue(audio.playSfx(Sonic3kSfx.SPRING.id));
        present(1);
        drain();
    }

    /** Includes the first V-INT service with the transport released. */
    private int presentThroughChantExit() {
        for (int frames = 1; frames <= 120; frames++) {
            present(1);
            if (audio.captureLogicalSnapshot().presentation().smpsSession().segaPcmTransport() == null) {
                present(1);
                return frames + 1;
            }
        }
        return fail("the ROM-backed SEGA transport did not finish");
    }

    private void assertFreshRequestsPlay(Sonic3kAudioResourceProfile resources) {
        int musicId = resources.musicId(0x04);
        audio.playMusic(musicId);
        audio.playSfx(Sonic3kSfx.SKID.id);
        present(1);
        var activeMusic = audio.captureLogicalSnapshot().presentation().activeMusic();
        assertNotNull(activeMusic, "a new song reaches the first service after the chant");
        assertEquals(musicId, activeMusic.musicId());
        assertTrue(audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                .anyMatch(entry -> entry.sfx() && entry.source().id() == Sonic3kSfx.SKID.id),
                "a new SFX request reaches the first service after the chant");
    }

    private void installPalSynthesis() {
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.REGION, "PAL");
        config.setSessionOverride(SonicConfiguration.AUDIO_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.AUDIO_MUSIC_VOLUME, 100);
        audio.setNativeCompatiblePcmCapture(null);
        audio.setBackend(new HeadlessSmpsAudioBackend(config, GameServices.profiler(), audio, audio));
        install(SONIC_3);
    }

    private void install(Sonic3kAudioResourceProfile resources) {
        audio.installMatchedSource(roms.get(resources), profiles.get(resources), rulesFor(profiles.get(resources)));
        audio.setSoundMap(profiles.get(resources).getSoundMap());
    }

    private void present(int frames) {
        for (int frame = 0; frame < frames; frame++) audio.presentFrame(PresentationMode.FORWARD);
    }

    private short[] drain() {
        return drain(65_536);
    }

    private short[] drain(int capacity) {
        short[] buffer = new short[2 * capacity];
        int frames = audio.drainNativeCompatiblePcm(buffer, 0, buffer.length / 2);
        assertTrue(frames < buffer.length / 2, "the bounded buffer drained the entire produced window");
        assertTrue(frames > 0, "the no-device path really rendered PCM");
        return Arrays.copyOf(buffer, frames * 2);
    }

    private static void assertSounds(short[] pcm, String source) {
        for (short sample : pcm) if (sample != 0) return;
        fail(source + " produced only silence");
    }
}
