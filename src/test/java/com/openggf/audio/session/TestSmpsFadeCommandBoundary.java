package com.openggf.audio.session;

import com.openggf.audio.driver.SmpsDriver;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsPhysicalPolicy;
import com.openggf.game.sonic3k.audio.Sonic3kStatefulCommandPolicy;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestSmpsFadeCommandBoundary {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void restoringAnArmedFadeSkipsTheSameFirstService(boolean rollback) {
        var settings = SmpsSessionTestFixtures.settings();
        var policy = Sonic3kSmpsPhysicalPolicy.INSTANCE;
        var commands = Sonic3kStatefulCommandPolicy.INSTANCE;
        try (var session = new SmpsDriverSession(settings, policy, new SmpsSessionTestFixtures.RecordingObserver(),
                new SmpsSessionProfileFingerprint("s3k", 0, policy.identity(), settings, commands.identity()),
                new SmpsDriverSessionConfiguration(commands))) {
            session.install();
            addSustainedTrack(session, false, 0);
            session.serviceForward();
            session.applyCommand(new SmpsSessionCommand.FadeMusic(1, 1));
            var music = session.logicalDriverForTesting().firstMusicSequencer();
            if (rollback) {
                var state = music.captureLiveCommandMutation();
                assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
                music.rollbackLiveCommandMutation(state);
            } else {
                var state = music.captureSnapshot();
                assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
                music.restoreSnapshot(state);
            }
            assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
            assertEquals(1, session.captureLogicalSnapshot().fadeOutTimeout());
            assertEquals(SmpsServiceOutcome.GLOBAL_STOP_CONSUMED, session.serviceForward());
        }
    }

    @Test
    void songlessFadeCompletionStopsSfxAndClearsRetainedControls() {
        assertTerminalFade(false);
    }

    @Test
    void musicFadeCompletionStopsAllSoundOnTheTerminalStep() {
        assertTerminalFade(true);
    }

    private static void assertTerminalFade(boolean withMusic) {
        List<SmpsChipWrite> writes = new ArrayList<>();
        var observer = new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int register, int value) {
                writes.add(new SmpsChipWrite.Ym2612(port, register, value));
            }
            @Override public void onPsgWrite(int value) {
                writes.add(new SmpsChipWrite.Psg(value));
            }
        };
        var settings = SmpsSessionTestFixtures.settings();
        var policy = Sonic3kSmpsPhysicalPolicy.INSTANCE;
        var commands = Sonic3kStatefulCommandPolicy.INSTANCE;
        try (var session = new SmpsDriverSession(settings, policy, observer,
                new SmpsSessionProfileFingerprint("s3k", 0, policy.identity(), settings, commands.identity()),
                new SmpsDriverSessionConfiguration(commands))) {
            session.install();
            if (withMusic) {
                addSustainedTrack(session, false, 0);
            }
            addSustainedTrack(session, true, 2);
            session.serviceForward();
            session.applyCommand(new SmpsSessionCommand.FadeMusic(1, 1));
            if (withMusic) {
                // An out-of-service fade command does not step in its arming service.
                assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
                assertEquals(1, session.captureLogicalSnapshot().fadeOutTimeout());
            }
            session.applyCommand(new SmpsSessionCommand.SetSpeedShoes(true));
            session.applyCommand(new SmpsSessionCommand.SetSpeedMultiplier(2));

            writes.clear();
            assertEquals(SmpsServiceOutcome.GLOBAL_STOP_CONSUMED, session.serviceForward());
            List<SmpsChipWrite> expectedWrites = new ArrayList<>();
            if (withMusic) {
                // zUpdateSFXTracks precedes zDoMusicFadeOut: the sustained
                // FM3 SFX writes its frequency before the terminal stop.
                expectedWrites.add(new SmpsChipWrite.Ym2612(0, 0xa6, 0));
                expectedWrites.add(new SmpsChipWrite.Ym2612(0, 0xa2, 0));
            }
            expectedWrites.addAll(policy.stopAll().writes());
            assertEquals(expectedWrites, writes,
                    "terminal fade must invoke stop-all without an extra TL or note update");
            assertTrue(session.captureLogicalSnapshot().sequencers().isEmpty());
            assertFalse(session.captureSnapshot().speedShoesEnabled());
            assertEquals(1, session.captureSnapshot().speedMultiplier());
            assertEquals(0, session.captureLogicalSnapshot().fadeOutTimeout());
            assertTrue(session.capturePhysicalSnapshotForTesting().outputSilenced());
            assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
        }
    }

    @Test
    void directReadMusicFadeUsesTheSameTerminalStop() {
        var settings = SmpsSessionTestFixtures.settings();
        var policy = Sonic3kSmpsPhysicalPolicy.INSTANCE;
        var commands = Sonic3kStatefulCommandPolicy.INSTANCE;
        try (var session = new SmpsDriverSession(settings, policy, ChipWriteObserver.NONE,
                new SmpsSessionProfileFingerprint("s3k", 0, policy.identity(), settings, commands.identity()),
                new SmpsDriverSessionConfiguration(commands))) {
            session.install();
            addSustainedTrack(session, false, 0);
            addSustainedTrack(session, true, 2);
            session.applyCommand(new SmpsSessionCommand.FadeMusic(2, 2));

            // The first service skips the arming phase. Steps are on services 3 and 5.
            short[] pcm = new short[5 * 735 * 2];
            session.readDirect(pcm, pcm.length - 2);
            assertEquals(1, session.captureLogicalSnapshot().fadeOutTimeout());
            assertFalse(session.captureLogicalSnapshot().sequencers().isEmpty());
            session.readDirect(pcm, 2);

            assertTrue(session.captureLogicalSnapshot().sequencers().isEmpty());
            assertTrue(session.capturePhysicalSnapshotForTesting().outputSilenced());
        }
    }

    @ParameterizedTest
    @EnumSource(SmpsDriver.ReadMode.class)
    void songlessDirectReadStopsOnTheSameServiceAsForward(SmpsDriver.ReadMode mode) {
        assertSonglessDirectRead(mode, SmpsSequencer.Region.NTSC, 44_100, 735);
        assertSonglessDirectRead(mode, SmpsSequencer.Region.PAL, 48_000, 960);
    }

    private static void assertSonglessDirectRead(SmpsDriver.ReadMode mode,
            SmpsSequencer.Region region, int sampleRate, int framesPerService) {
        var settings = new SmpsPhysicalDevice.Settings(sampleRate, false);
        var policy = Sonic3kSmpsPhysicalPolicy.INSTANCE;
        var commands = Sonic3kStatefulCommandPolicy.INSTANCE;
        var configuration = new SmpsDriverSessionConfiguration(commands, region);
        List<SmpsChipWrite> forwardWrites = new ArrayList<>();
        List<SmpsChipWrite> directWrites = new ArrayList<>();
        try (var forward = new SmpsDriverSession(settings, policy, observe(forwardWrites),
                    new SmpsSessionProfileFingerprint("s3k", 0, policy.identity(), settings, commands.identity()),
                    configuration);
                var direct = new OwnedSmpsAudioStream("s3k", 0, settings, policy,
                    observe(directWrites), configuration)) {
            forward.install();
            direct.logicalDriver().setReadModeForTesting(mode);
            forward.applyCommand(new SmpsSessionCommand.FadeMusic(2, 6));
            direct.fadeOutMusic(2, 6);
            forwardWrites.clear();
            directWrites.clear();

            // zDoMusicFadeOut (Sound/Z80 Sound Driver.asm:2331-2355) decrements
            // first, so the second step reaches zStopAllSound on service 12.
            for (int service = 1; service < 12; service++) {
                assertEquals(SmpsServiceOutcome.ORDINARY, forward.serviceForward());
            }
            int[] chunks = {1, 127, 1024, 93, 511};
            short[] pcm = new short[2048];
            int remaining = 12 * framesPerService - 1;
            for (int index = 0; remaining > 0; index++) {
                int frames = Math.min(remaining, chunks[index % chunks.length]);
                assertEquals(frames * 2, direct.read(pcm, frames * 2));
                remaining -= frames;
            }
            assertEquals(forward.captureLogicalSnapshot().fadeOutTimeout(),
                    direct.logicalDriver().captureSnapshot().fadeOutTimeout());
            assertEquals(forward.captureLogicalSnapshot().fadeDelayTimeout(),
                    direct.logicalDriver().captureSnapshot().fadeDelayTimeout());
            assertTrue(directWrites.isEmpty());

            assertEquals(SmpsServiceOutcome.GLOBAL_STOP_CONSUMED, forward.serviceForward());
            assertEquals(2, direct.read(pcm, 2));
            assertEquals(policy.stopAll().writes(), forwardWrites);
            assertEquals(forwardWrites, directWrites);
            assertEquals(0, direct.logicalDriver().captureSnapshot().fadeOutTimeout());
            assertTrue(direct.logicalDriver().captureSnapshot().sequencers().isEmpty());
            direct.read(pcm);
            assertEquals(forwardWrites, directWrites, "the terminal stop occurs once");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void songlessFadeDoesNotAddAGlobalStopToS2OrCd(boolean cd) {
        var profile = cd ? new SonicCdAudioProfile(() -> null) : new Sonic2AudioProfile();
        var settings = SmpsSessionTestFixtures.settings();
        var policy = profile.smpsPhysicalPolicy();
        var commands = profile.smpsStatefulCommandPolicy();
        List<SmpsChipWrite> writes = new ArrayList<>();
        try (var session = new SmpsDriverSession(settings, policy, observe(writes),
                new SmpsSessionProfileFingerprint("control", 0, policy.identity(), settings, commands.identity()),
                new SmpsDriverSessionConfiguration(commands))) {
            session.install();
            session.applyCommand(new SmpsSessionCommand.FadeMusic(2, 1));
            writes.clear();
            for (int service = 0; service < 8; service++) {
                assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
            }
            assertEquals(0, session.captureLogicalSnapshot().fadeOutTimeout());
            assertTrue(writes.isEmpty());
        }
    }

    private static ChipWriteObserver observe(List<SmpsChipWrite> writes) {
        return new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int register, int value) {
                writes.add(new SmpsChipWrite.Ym2612(port, register, value));
            }
            @Override public void onPsgWrite(int value) {
                writes.add(new SmpsChipWrite.Psg(value));
            }
        };
    }

    @Test
    void terminalStopPrecedesAndPreservesTheLaterRequestPhase() {
        var settings = SmpsSessionTestFixtures.settings();
        var policy = Sonic3kSmpsPhysicalPolicy.INSTANCE;
        var commands = Sonic3kStatefulCommandPolicy.INSTANCE;
        try (var session = new SmpsDriverSession(settings, policy, ChipWriteObserver.NONE,
                new SmpsSessionProfileFingerprint("s3k", 0, policy.identity(), settings, commands.identity()),
                new SmpsDriverSessionConfiguration(commands))) {
            session.install();
            addSustainedTrack(session, true, 2);
            session.applyCommand(new SmpsSessionCommand.FadeMusic(1, 1));
            var driver = session.logicalDriverForTesting();
            driver.submitServiceRequest(() -> {
                assertTrue(driver.captureSnapshot().sequencers().isEmpty(),
                        "the expired fade stops old slots before the queue is dispatched");
                addSustainedTrack(session, true, 4);
            });

            assertEquals(SmpsServiceOutcome.GLOBAL_STOP_CONSUMED, session.serviceForward());

            assertEquals(1, session.captureLogicalSnapshot().sequencers().size());
            assertEquals(4, session.captureLogicalSnapshot().sequencers().getFirst()
                    .snapshot().tracks().getFirst().channelId());
        }
    }

    @Test
    void donorDriverFadeRetainsLocalNoteOffWhenHostDoesNotOwnGlobalStop() {
        var profile = new com.openggf.game.sonic1.audio.Sonic1AudioProfile();
        var settings = SmpsSessionTestFixtures.settings();
        var policy = profile.smpsPhysicalPolicy();
        var commands = profile.smpsStatefulCommandPolicy();
        List<Integer> keys = new ArrayList<>();
        var observer = new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int register, int value) {
                if (port == 0 && register == 0x28) {
                    keys.add(value);
                }
            }
            @Override public void onPsgWrite(int value) { }
        };
        try (var session = new SmpsDriverSession(settings, policy, observer,
                new SmpsSessionProfileFingerprint("s1", 0, policy.identity(), settings, commands.identity()),
                new SmpsDriverSessionConfiguration(commands))) {
            session.install();
            // S3K donor content under the S1 host must keep its existing local
            // fade tail; only a host that owns global stop may suppress it.
            addSustainedTrack(session, false, 0);
            session.serviceForward();
            session.applyCommand(new SmpsSessionCommand.FadeMusic(1, 1));
            session.serviceForward();
            keys.clear();

            assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());
            assertEquals(SmpsServiceOutcome.ORDINARY, session.serviceForward());

            assertTrue(keys.contains(0), "a declined host stop must not lose the source-local key off");
        }
    }

    private static void addSustainedTrack(SmpsDriverSession session, boolean sfx, int channel) {
        var data = new com.openggf.audio.AudioTestFixtures.StubSmpsData("terminal-" + channel);
        data.setId(0x81 + channel);
        var sequencer = new com.openggf.audio.smps.SmpsSequencer(data,
                com.openggf.audio.AudioTestFixtures.EMPTY_DAC, session.logicalDriverForTesting(),
                () -> { }, new com.openggf.game.sonic3k.audio.Sonic3kAudioProfile().getSequencerConfig());
        var track = com.openggf.audio.smps.SmpsSequencerTestAccess.addActiveFmTrack(sequencer, channel);
        track.duration = 1000;
        sequencer.setSfxMode(sfx);
        session.logicalDriverForTesting().addSequencer(sequencer, sfx);
    }

    @Test
    void hostFadeArmsCountersAndSilencesPsgEvenWithoutMusic() {
        List<Integer> writes = new ArrayList<>();
        ChipWriteObserver observer = new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int register, int value) { }
            @Override public void onPsgWrite(int value) { writes.add(value); }
        };
        try (OwnedSmpsAudioStream stream = new OwnedSmpsAudioStream("fade-test", 0,
                SmpsSessionTestFixtures.settings(), Sonic3kSmpsPhysicalPolicy.INSTANCE, observer,
                new SmpsDriverSessionConfiguration(Sonic3kStatefulCommandPolicy.INSTANCE))) {
            assertTrue(stream.logicalDriver().captureSnapshot().sequencers().isEmpty());
            writes.clear();
            var idle = stream.logicalDriver().captureSnapshot();
            stream.fadeOutMusic(0x28, 6);
            var state = stream.logicalDriver().captureSnapshot();
            assertNotEquals(idle, state, "even a songless fade changes the saved driver state");
            assertEquals(0x28, state.fadeOutTimeout());
            assertEquals(6, state.fadeDelay());
            assertEquals(6, state.fadeDelayTimeout());
            assertTrue(state.driverOwnedFade());
            assertEquals(List.of(0x9f, 0xbf, 0xdf, 0xff), writes);
        }
    }
}
