package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.SmpsTrackSnapshot;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.audio.synth.VirtualSynthesizer;
import com.openggf.data.Rom;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2SmpsSequencerConfig;
import com.openggf.game.sonic2.audio.smps.Sonic2SmpsData;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.audio.smps.SmpsSequencer.TrackType.PSG;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class TestSonic2NoteFill {
    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void oneUpCutsTheOpeningNotesOnceEvenWhenTempoWaitHoldsTheirDuration() {
        AudioManager audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath()));
            AudioManagerInternalAccess.installMatchedSource(audio, rom, new Sonic2AudioProfile(), AudioRules.DEFAULT);
            NoteWrites writes = new NoteWrites();
            audio.setChipWriteObserver(writes);
            startMusic(audio, Sonic2Music.EMERALD_HILL);
            startMusic(audio, Sonic2Music.EXTRA_LIFE);

            // ExtraLife_PSG1, ExtraLife_FM2 and ExtraLife_Jump01 all begin with
            // E8 06. The first note is twelve duration ticks, including a delay
            // during the six continuing passes that count down its fill.
            for (int i = 0; i < 5; i++) audio.presentFrame(PresentationMode.FORWARD);
            SmpsTrackSnapshot before = psg1(audio);
            assertEquals(6, before.envPos());
            assertFalse(before.resting());

            writes.events.clear();
            audio.presentFrame(PresentationMode.FORWARD);
            SmpsTrackSnapshot cut = psg1(audio);
            assertEquals(List.of(0, 1, 4, 0x9f), writes.events);
            assertTrue(cut.resting());
            assertEquals(0, cut.fillCounter());
            assertEquals(before.envPos(), cut.envPos(), "expiry skips the envelope step");

            writes.events.clear();
            audio.presentFrame(PresentationMode.FORWARD);
            assertTrue(writes.events.isEmpty(), "the resting note stays silent");
            assertEquals(cut.envPos() + 1, psg1(audio).envPos());
        } finally {
            audio.destroy();
        }
    }

    private static void startMusic(AudioManager audio, Sonic2Music song) {
        audio.playMusic(song.id);
        for (int i = 0; i < 30; i++) {
            audio.presentFrame(PresentationMode.FORWARD);
            if (audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                    .anyMatch(e -> !e.sfx() && e.smpsData().getId() == song.id)) return;
        }
        fail("Song did not start: " + song);
    }

    private static SmpsTrackSnapshot psg1(AudioManager audio) {
        return audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                .filter(e -> !e.sfx()).flatMap(e -> e.snapshot().tracks().stream())
                .filter(t -> t.type() == PSG && t.channelId() == 0).findFirst().orElseThrow();
    }

    @Test
    void tiedNotesCarryTheRemainingFillUnlessE8ReplacesIt() {
        // FM1 and PSG1 read one score. The second note ties with three passes
        // left, the third explicitly arms one, then E8 00 disables the fill.
        byte[] music = {
                0, 0, 2, 1, 1, (byte) 0xff,
                20, 0, 0, 0, 21, 0, 0, 0, 21, 0, 0, 0, 0, 0,
                (byte) 0xf2,
                (byte) 0xe8, 4, (byte) 0x91, 2,
                (byte) 0xe7, (byte) 0x92, 4,
                (byte) 0xe8, 1, (byte) 0xe7, (byte) 0x93, 2,
                (byte) 0xe8, 0, (byte) 0xe7, (byte) 0x94, 2,
                (byte) 0xf2
        };
        NoteWrites writes = new NoteWrites();
        var synth = new VirtualSynthesizer();
        synth.setChipWriteObserver(writes);
        var song = new SmpsSequencer(new Sonic2SmpsData(music), null, synth, () -> {},
                Sonic2SmpsSequencerConfig.CONFIG);
        for (int passes : new int[]{5, 1}) {
            for (int i = 0; i < passes; i++) song.serviceOuterFrame();
            writes.events.clear();
            song.serviceOuterFrame();
            assertEquals(List.of(0x9f), writes.events, "HOLD suppresses only the FM key-off");
            assertEquals(2, song.captureSnapshot().tracks().stream()
                    .filter(t -> t.active() && t.tieNext() && t.resting() && t.fillCounter() == 0)
                    .count(), "both tracks still expire");
        }
        song.serviceOuterFrame();
        writes.events.clear();
        song.serviceOuterFrame();
        assertTrue(writes.events.isEmpty());
        assertEquals(2, song.captureSnapshot().tracks().stream()
                .filter(t -> t.active() && !t.resting() && t.fill() == 0).count());
    }

    @Test
    void psgVolumeChangesAreSilentUntilTheNoteUsesTheirSum() {
        // cfChangePSGVolume (s2.sounddriver.asm:3243-3246) changes track RAM.
        // The note following both EC commands is the sole attenuation write.
        byte[] music = {
                0, 0, 1, 1, 1, (byte) 0xff,
                16, 0, 0, 0, 17, 0, 0, 5, 0, 0,
                (byte) 0xf2,
                (byte) 0x91, 2, (byte) 0xec, -1, (byte) 0xec, 3, (byte) 0x93, 4, (byte) 0xf2
        };
        var synth = new VirtualSynthesizer();
        var writes = new NoteWrites();
        synth.setChipWriteObserver(writes);
        var song = new SmpsSequencer(new Sonic2SmpsData(music), null, synth, () -> {},
                Sonic2SmpsSequencerConfig.CONFIG);
        for (int i = 0; i < 3; i++) song.serviceOuterFrame();
        assertEquals(List.of(0x95, 0x97), writes.events.stream().filter(b -> (b & 0xf0) == 0x90).toList());
    }

    private static final class NoteWrites implements ChipWriteObserver {
        final List<Integer> events = new ArrayList<>();

        @Override
        public void onYm2612Write(int port, int register, int value) {
            if (port == 0 && register == 0x28 && value < 8) events.add(value);
        }

        @Override
        public void onPsgWrite(int value) {
            events.add(value);
        }
    }
}
