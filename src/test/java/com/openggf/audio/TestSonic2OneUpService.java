package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.SmpsDriverSnapshot;
import com.openggf.audio.rewind.SmpsSequencerSnapshot;
import com.openggf.audio.session.SmpsChipWrite;
import com.openggf.audio.session.SmpsDriverSession;
import com.openggf.audio.session.SmpsSessionTestSupport;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2AudioRules;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2NativePausePolicy;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic2.audio.Sonic2SoundRequestPipeline.DispatchKind;
import com.openggf.game.sonic2.audio.Sonic2SoundRequestService.Dispatch;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_2)
class TestSonic2OneUpService {
    private final AudioManager audio = AudioManagerInternalAccess.createDeviceFreePresentation();
    private final List<SmpsChipWrite> writes = new ArrayList<>();
    private final List<Dispatch> requests = new ArrayList<>();

    @BeforeEach
    void install() throws IOException {
        var profile = new Sonic2AudioProfile(event -> {
            if (event instanceof Dispatch dispatch) requests.add(dispatch);
        });
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                profile, Sonic2AudioRules.RULES);
        audio.setSoundMap(profile.getSoundMap());
        audio.setChipWriteObserver(new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int reg, int value) {
                if (reg != 0x2A) writes.add(new SmpsChipWrite.Ym2612(port, reg, value));
            }

            @Override public void onPsgWrite(int value) {
                writes.add(new SmpsChipWrite.Psg(value));
            }
        });
    }

    @AfterEach
    void close() {
        audio.destroy();
    }

    @ParameterizedTest
    @CsvSource({"EMERALD_HILL, 0x80", "GOT_EMERALD, 0x00"})
    void restoresInsideTheLastJingleService(Sonic2Music song, int dac) {
        start(song);
        for (int i = 0; i < 12; i++) step();
        advanceToRestore();
        var jingle = audio.captureLogicalSnapshot();
        var saved = music(jingle.presentation().smpsLogical().savedOverrides().getFirst().logical());
        step();

        // cfFadeInToPrevious (s2.sounddriver.asm:3084-3163) returns directly to
        // zUpdateDAC. The interrupted music does not get a track or fade step yet.
        var restored = audio.captureLogicalSnapshot().presentation();
        var resumed = music(restored.smpsLogical());
        assertNotNull(resumed, "E4 cannot leave a service without the interrupted music");
        assertEquals(song.id, restored.activeMusic().musicId());
        assertTrue(restored.overrideStack().isEmpty());
        assertTrue(restored.smpsLogical().savedOverrides().isEmpty());
        assertNull(restored.smpsLogical().pendingService());
        assertFalse(restored.pendingRestore());
        assertEquals(saved.tempoAccumulator(), resumed.tempoAccumulator());
        assertTrue(restored.sfxBlocked());
        assertTrue(resumed.fade().active());
        assertEquals(0x28, resumed.fade().steps());
        int fm = 0, psg = 0;
        for (int i = 0; i < saved.tracks().size(); i++) {
            var before = saved.tracks().get(i);
            var after = resumed.tracks().get(i);
            assertEquals(before.pos(), after.pos());
            assertEquals(before.duration(), after.duration());
            if (before.active() && before.type() != SmpsSequencer.TrackType.DAC) {
                if (before.type() == SmpsSequencer.TrackType.FM) fm++;
                else psg++;
                assertTrue(after.resting());
                assertEquals(before.volumeOffset() + 0x28, after.volumeOffset());
            }
        }
        assertEquals(fm, writes.stream().filter(w -> w instanceof SmpsChipWrite.Ym2612 ym
                && (ym.register() & 0xFC) == 0xB0).count(), "one restored voice per playing FM");
        assertEquals(psg, writes.stream().filter(SmpsChipWrite.Psg.class::isInstance).count());
        // zBGMLoad (s2.sounddriver.asm:1889-1937) chooses DAC by FM6 use.
        assertEquals(new SmpsChipWrite.Ym2612(0, 0x2B, dac), writes.getLast());
        assertFalse(writes.stream().anyMatch(w -> w instanceof SmpsChipWrite.Ym2612 ym
                && ym.register() == 0x28), "no extra key-offs from the ending jingle");
        int restoreWrites = writes.size();
        var both = new ArrayList<>(writes);
        step();
        both.addAll(writes);
        var firstStep = audio.shadowSmpsDriverSnapshotForTesting();
        assertEquals(0x27, music(firstStep).fade().steps());

        // The source service still owns E4 when one packet spans both services.
        audio.restoreLogicalSnapshot(jingle);
        audio.presentFrame(PresentationMode.SILENT);
        var intents = new ArrayList<AudioMutatorAccess.Kind>();
        try (var binding = AudioMutatorAccess.bind(audio, intent -> intents.add(intent.kind()))) {
            audio.setForwardPlaybackRate(2);
            assertRollbackOnWrite(restoreWrites + 1);
            assertTrue(intents.isEmpty());
            step();
            assertEquals(List.of(AudioMutatorAccess.Kind.NATURAL_RESTORE), intents);
        }
        assertEquals(both, writes);
        AudioSnapshotAssertions.assertDeepSnapshotEquals(firstStep,
                audio.shadowSmpsDriverSnapshotForTesting());
    }

    private void assertRollbackOnWrite(int ordinal) {
        var before = audio.captureLogicalSnapshot();
        var session = AudioManagerTestDiagnostics.presentationField(
                audio, "shadowSmpsSession", SmpsDriverSession.class);
        var failure = new IllegalStateException("fail physical write " + ordinal);
        int[] seen = {0};
        SmpsSessionTestSupport.setPhysicalWriteInterceptor(session, write -> {
            if (++seen[0] == ordinal) throw failure;
        });
        try {
            assertSame(failure, assertThrows(IllegalStateException.class, this::step));
            AudioSnapshotAssertions.assertDeepSnapshotEquals(before, audio.captureLogicalSnapshot());
        } finally {
            SmpsSessionTestSupport.setPhysicalWriteInterceptor(session, ignored -> { });
        }
    }

    @Test
    void restoreFadeWritesTheNoiseTrackVolumeEvenWhenItsEnvelopeIsHolding() {
        start(Sonic2Music.EMERALD_HILL);
        advanceToRestore();
        step();
        boolean sawStep = false, sawWait = false;
        for (int i = 0; i < 120; i++) {
            var song = music(audio.shadowSmpsDriverSnapshotForTesting());
            var noise = song.tracks().getLast();
            step();
            if (!noise.noiseMode() || noise.resting() || !noise.envHold() || noise.duration() <= 1
                    || noise.volumeOffset() > 0x0F || noise.envValue() == 0) continue;
            var levels = writes.stream().filter(w -> w instanceof SmpsChipWrite.Psg psg
                    && (psg.value() & 0xF0) == 0xF0).toList();
            if (song.fade().delayCounter() == 0) {
                // zUpdateFadeIn (s2.sounddriver.asm:2725-2780) bypasses the envelope.
                assertEquals(List.of(new SmpsChipWrite.Psg(0xF0 | (noise.volumeOffset() - 1))), levels);
                sawStep = true;
            } else {
                assertTrue(levels.isEmpty(), "zVolEnvHold leaves the channel alone between fade steps");
                sawWait = true;
            }
        }
        assertTrue(sawStep && sawWait, "exercise both paths below saturation");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 120})
    void anotherOneUpSavesTheCurrentFadeStepAndResumesItsWait(int elapsed) {
        start(Sonic2Music.EMERALD_HILL);
        start(Sonic2Music.EXTRA_LIFE);
        var openingWrites = List.copyOf(writes);
        var opening = music(audio.shadowSmpsDriverSnapshotForTesting());
        advanceJingleToRestore();
        step();
        for (int i = 0; i < elapsed; i++) step();
        var before = audio.captureLogicalSnapshot();
        var song = music(before.presentation().smpsLogical());
        step();
        var expected = music(audio.shadowSmpsDriverSnapshotForTesting()).fade();
        var expectedWrites = new ArrayList<SmpsChipWrite>();
        if (elapsed == 0) {
            assertFalse(writes.isEmpty());
            expectedWrites.addAll(writes);
        }
        int firstJingleWrite = expectedWrites.size() + 1;
        expectedWrites.addAll(openingWrites);

        audio.restoreLogicalSnapshot(before);
        AudioManagerInternalAccess.playRingExtraLife(audio);
        if (elapsed == 0) {
            assertRollbackOnWrite(1);
            assertRollbackOnWrite(firstJingleWrite);
        }
        step();
        var jingle = audio.shadowSmpsDriverSnapshotForTesting();
        assertEquals(Sonic2Music.EXTRA_LIFE.id, jingle.sequencers().getFirst().source().id());
        assertEquals(1, jingle.savedOverrides().size());
        var saved = music(jingle.savedOverrides().getFirst().logical());
        // zUpdateEverything (s2.sounddriver.asm:411-429) steps the fade before
        // zPlayMusic saves the interrupted song, with no intervening track walk.
        assertEquals(expected, saved.fade());
        assertEquals(song.tempoAccumulator(), saved.tempoAccumulator());
        assertEquals(opening.tempoAccumulator(), music(jingle).tempoAccumulator());
        assertEquals(expectedWrites, writes, "one fade pass followed by one jingle start");

        advanceJingleToRestore();
        step();
        var restored = music(audio.shadowSmpsDriverSnapshotForTesting());
        assertEquals(0x28, restored.fade().steps());
        assertEquals(expected.delayCounter(), restored.fade().delayCounter());
        var fm = saved.tracks().get(1);
        assertEquals(fm.volumeOffset() + 0x28 - expected.steps(), restored.tracks().get(1).volumeOffset());
        for (int service = 1; service < 120 + expected.delayCounter(); service++) step();
        assertRingDispatch(false);
        assertRingDispatch(true);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void firstRingDispatchFollowsAllFortyFadeStepsAndTheirWaits(boolean loaded) {
        if (loaded) start(Sonic2Music.EMERALD_HILL);
        advanceToRestore();
        step();
        // zUpdateEverything (s2.sounddriver.asm:411-429) calls zUpdateFadeIn
        // (s2.sounddriver.asm:2725-2745) before dispatch. 40 steps with two waits each.
        for (int service = 1; service <= 121; service++) {
            assertRingDispatch(service == 121);
            var current = music(audio.shadowSmpsDriverSnapshotForTesting());
            if (!loaded) assertNull(current);
            else if (service >= 118) {
                assertEquals(0, current.fade().steps());
                assertEquals(Math.max(0, 120 - service), current.fade().delayCounter());
                assertEquals(service <= 120, current.fade().active());
                assertEquals(service <= 120, current.tracks().getFirst().dacMuted());
            }
        }
    }

    @Test
    void lastTwoWaitsFitOneDoubleRatePacketAndResumeDoesNotConsumeTheClear() {
        start(Sonic2Music.EMERALD_HILL);
        advanceToRestore();
        step();
        audio.setForwardPlaybackRate(2);
        for (int i = 0; i < 59; i++) step();
        assertRingDispatch(false); // +119 and +120
        audio.setForwardPlaybackRate(1);
        var pause = AudioNativePauseAccess.bind(audio);
        pause.requestPause();
        step();
        var paused = audio.captureLogicalSnapshot().presentation();
        assertTrue(paused.smpsSession().nativePause().paused());
        assertTrue(paused.sfxBlocked());
        assertTrue(music(paused.smpsLogical()).fade().active());
        pause.requestResume();
        assertRollbackOnWrite(1);
        step();
        assertTrue(music(audio.shadowSmpsDriverSnapshotForTesting()).fade().active());
        assertRingDispatch(true); // +121
    }

    @Test
    void immediateSongLoadStopsEffectsByChannelThenSilencesTheChipOnce() {
        start(Sonic2Music.EMERALD_HILL);
        audio.playSfx(Sonic2Sfx.SPINDASH_CHARGE.id); // FM5 admitted before FM4
        step();
        audio.playSfx(Sonic2Sfx.SPRING.id);
        step();
        step();
        audio.playMusicMailboxNativeRequest(Sonic2Music.EXTRA_LIFE.nativeId);
        assertRollbackOnWrite(1);
        step();
        // zInitMusicPlayback shares zFMSilenceAll and zPSGSilenceAll with
        // zPauseMusic, including descending keys across both parts.
        var silence = Sonic2NativePausePolicy.INSTANCE.pause().writes();
        assertEquals(202, silence.size());
        int start = java.util.Collections.indexOfSubList(writes, silence);
        assertTrue(start > 0, "zInitMusicPlayback must follow the SFX releases");
        assertEquals(start, java.util.Collections.lastIndexOfSubList(writes, silence));
        assertEquals(List.of(4, 5, 2, 6, 1, 5, 0, 4), writes.subList(0, start + 6).stream()
                .filter(w -> w instanceof SmpsChipWrite.Ym2612 ym && ym.register() == 0x28)
                .map(w -> ((SmpsChipWrite.Ym2612) w).value()).toList());
        assertEquals(new SmpsChipWrite.Ym2612(0, 0x28, 6), writes.get(start + silence.size()),
                "the 1-up takes FM6 off before enabling DAC");
    }

    @Test
    void successiveSpinChargesAdjustTheHeaderOnceAndRetryFromTheSameKey() {
        start(Sonic2Music.EMERALD_HILL);
        assertEquals(-2, spinChargeKey());
        var first = audio.captureLogicalSnapshot();
        assertEquals(-1, spinChargeKey());
        var second = List.copyOf(writes);
        assertEquals(0, spinChargeKey());
        audio.restoreLogicalSnapshot(first);
        audio.presentFrame(PresentationMode.SILENT);
        audio.playSfx(GameSound.SPINDASH_CHARGE);
        assertRollbackOnWrite(1);
        step();
        assertEquals(second, writes);
        // zPlaySound_CheckSpindash (s2.sounddriver.asm:2152-2175) caps
        // the extra key at 11. The charging service counts toward the 60
        // invocations before the next rev starts over (:431-436).
        for (int extra = 2; extra <= 11; extra++) assertEquals(extra - 2, spinChargeKey());
        for (int i = 0; i < 58; i++) step();
        assertEquals(9, spinChargeKey());
        for (int i = 0; i < 59; i++) step();
        assertEquals(-2, spinChargeKey());
    }

    private int spinChargeKey() {
        audio.playSfx(GameSound.SPINDASH_CHARGE);
        step();
        return audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                .filter(entry -> entry.sfx() && entry.source().id() == Sonic2Sfx.SPINDASH_CHARGE.id)
                .findFirst().orElseThrow()
                .snapshot().tracks().getFirst().keyOffset();
    }

    private void assertRingDispatch(boolean admitted) {
        audio.playSfx(GameSound.RING);
        step();
        assertEquals(1, requests.size());
        var request = requests.getFirst();
        // zPlaySound_CheckRing (s2.sounddriver.asm:2116-2135) rejects before
        // toggling the ring speaker, so the first accepted request selects left.
        assertEquals(admitted ? DispatchKind.NOT_YET_DISPATCHED : DispatchKind.REFUSED_ONE_UP_OR_FADE_IN,
                request.kind());
        if (admitted) assertEquals(Sonic2Sfx.RING_LEFT.id, request.selectedRequestId());
        assertEquals(admitted, audio.shadowSmpsDriverSnapshotForTesting().sequencers()
                .stream().anyMatch(SmpsDriverSnapshot.SequencerEntry::sfx));
    }

    private void start(Sonic2Music song) {
        audio.playMusic(song.id);
        for (int i = 0; i < 60; i++) {
            step();
            if (audio.shadowSmpsDriverSnapshotForTesting().sequencers().stream()
                    .anyMatch(entry -> !entry.sfx() && entry.source().id() == song.id)) return;
        }
        fail("Song did not start: " + song);
    }

    private void advanceToRestore() {
        start(Sonic2Music.EXTRA_LIFE);
        advanceJingleToRestore();
    }

    private void advanceJingleToRestore() {
        // ExtraLife_DAC ends with smpsFade. TempoWait (s2.sounddriver.asm:596-619)
        // holds durations on a non-carry, even at one tick remaining.
        for (int i = 0; i < 900; i++) {
            var entry = audio.shadowSmpsDriverSnapshotForTesting().sequencers().getFirst();
            var song = entry.snapshot();
            var dac = song.tracks().getFirst();
            if (dac.duration() == 1 && song.tempoAccumulator() + song.tempoWeight() >= 0x100
                    && (entry.smpsData().dataByteAt(dac.pos()) & 0xFF) == 0xE4) return;
            step();
        }
        fail("Jingle did not reach E4");
    }

    private static SmpsSequencerSnapshot music(SmpsDriverSnapshot driver) {
        return driver.sequencers().stream().filter(entry -> !entry.sfx())
                .map(SmpsDriverSnapshot.SequencerEntry::snapshot).findFirst().orElse(null);
    }

    private void step() {
        writes.clear();
        requests.clear();
        audio.presentFrame(PresentationMode.FORWARD);
    }
}
