package com.openggf.tools.audio.parity;

import com.openggf.audio.driver.SmpsDriver;
import com.openggf.audio.session.OwnedSmpsAudioStream;
import com.openggf.audio.session.SmpsPhysicalDevice;
import com.openggf.audio.session.SmpsDriverSessionConfiguration;
import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.data.Rom;
import com.openggf.game.sonic1.audio.Sonic1AudioProfile;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic1.audio.Sonic1SmpsConstants;
import com.openggf.game.sonic1.audio.Sonic1SmpsSequencerConfig;
import com.openggf.game.sonic1.audio.smps.Sonic1SmpsLoader;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Plays the recorded song and requests through the real {@link SmpsDriver}.
 * Requests enter before the track walk of the recorded UpdateMusic service.
 * A dispatch to Sound_PlaySFX or Sound_PlaySpecial can still be refused.
 */
public final class S1OpenGgfSfxAudioCapture {
    private static final double SAMPLE_RATE = 44_100.0;

    private S1OpenGgfSfxAudioCapture() {
    }

    public record CaptureResult(int recordCount, int dispatchCount) {
    }

    public static CaptureResult capture(Path reference, Path romPath, Path output) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(romPath, "romPath");
        Objects.requireNonNull(output, "output");
        AudioParityMetadata referenceMetadata = S1OpenGgfAudioCapture.readReferenceMetadata(reference);
        boolean gameplay = AudioParitySchema.GAMEPLAY_REFERENCE_CAPTURE.equals(referenceMetadata.capture());
        boolean runWindow =
                AudioParitySchema.RUN_WINDOW_REFERENCE_CAPTURE.equals(referenceMetadata.capture());
        if (!gameplay && !runWindow
                && !AudioParitySchema.SFX_REFERENCE_CAPTURE.equals(referenceMetadata.capture())) {
            throw new IllegalArgumentException(
                    "reference stream is not a BizHawk S1 SFX, gameplay or run-window capture");
        }
        // The sound-test and gameplay kinds are GHZ by construction: their
        // epoch is the GHZ1 level-start request. A per-song run window names
        // its own epoch song, and the host loads that one.
        int musicId = runWindow
                ? referenceMetadata.details().get("music_id").intValue()
                : Sonic1Music.GHZ.id;

        Map<Integer, List<Integer>> dispatchesByOrdinal = new HashMap<>();
        AudioParityJsonl.read(reference, tick -> {
            List<Integer> dispatches = tick.dispatches();
            if (dispatches != null && !dispatches.isEmpty()) {
                dispatchesByOrdinal.put(tick.ordinal(), dispatches);
            }
        });

        S1OpenGgfAudioCapture.verifyRomIdentity(romPath);
        try (Rom rom = S1OpenGgfAudioCapture.openRom(romPath)) {
            AudioParityMetadata outputMetadata;
            if (runWindow) {
                outputMetadata = AudioParityMetadata.openGgfRunWindow(
                        referenceMetadata.terminalRecordCount(), referenceMetadata.romSha1(),
                        referenceMetadata.romCrc32());
            } else if (gameplay) {
                outputMetadata = AudioParityMetadata.openGgfGameplay(
                        referenceMetadata.terminalRecordCount(), referenceMetadata.romSha1(),
                        referenceMetadata.romCrc32());
            } else {
                outputMetadata = AudioParityMetadata.openGgfSfx(
                        referenceMetadata.terminalRecordCount(), referenceMetadata.romSha1(),
                        referenceMetadata.romCrc32());
            }
            try (CaptureIterator ticks = new CaptureIterator(
                    rom, musicId, referenceMetadata.terminalRecordCount(),
                    dispatchesByOrdinal)) {
                AudioParityJsonl.writeNew(output, outputMetadata, ticks);
                return new CaptureResult(
                        referenceMetadata.terminalRecordCount(),
                        ticks.dispatchCount);
            }
        }
    }

    static final class CaptureIterator
            implements Iterator<AudioParityTick>, ChipWriteObserver,
            AutoCloseable {
        // The live session has no music sequencer after StopAllSound. Report
        // its empty state. It has no songless tempo counter to advance here.
        private static final S1AudioStateNormalizer.NormalizedState NO_MUSIC =
                new S1AudioStateNormalizer.NormalizedState(
                        new AudioParityTick.GlobalState(false, "none", null, null, false, 0, 0),
                        AudioParitySchema.ROLES.stream().map(AudioParityTrackState::inactive).toList());

        private final OwnedSmpsAudioStream stream;
        private final Sonic1SmpsLoader loader;
        private final AbstractSmpsData song;
        private final DacData dacData;
        private final SmpsDriver driver;
        private final S1OpenGgfAudioCapture.SongContract contract;
        private final Sonic1AudioProfile profile = new Sonic1AudioProfile();
        private final int terminalCount;
        private final Map<Integer, List<Integer>> dispatchesByOrdinal;
        private final List<AudioParityChipWrite> writes = new ArrayList<>();
        private int ordinal;
        private int dispatchCount;
        private int ringSpeaker;

        CaptureIterator(Rom rom, int musicId, int terminalCount,
                Map<Integer, List<Integer>> dispatchesByOrdinal) {
            loader = new Sonic1SmpsLoader(rom);
            song = Objects.requireNonNull(loader.loadMusic(musicId),
                    "S1 music 0x" + Integer.toHexString(musicId)
                            + " is absent from the verified ROM");
            dacData = Objects.requireNonNull(loader.loadDacData(),
                    "S1 DAC data is absent from the verified ROM");
            contract = S1OpenGgfAudioCapture.inspectSong(rom, song, musicId);
            this.terminalCount = terminalCount;
            this.dispatchesByOrdinal = dispatchesByOrdinal;
            stream = new OwnedSmpsAudioStream(
                    "s1-sfx-parity", 0,
                    new SmpsPhysicalDevice.Settings(
                            SAMPLE_RATE, false),
                    profile.smpsPhysicalPolicy(),
                    ChipWriteObserver.NONE,
                    new SmpsDriverSessionConfiguration(profile.smpsStatefulCommandPolicy()));
            driver = stream.logicalDriver();
            SmpsSequencer musicSequencer = new SmpsSequencer(song, dacData, driver, () -> { },
                    Sonic1SmpsSequencerConfig.CONFIG);
            musicSequencer.setSampleRate(SAMPLE_RATE);
            musicSequencer.setDispatchPointListener(() -> {
                for (int i = 0; i < deferredFades; i++) {
                    stream.armFadeOut(S1_FADE_OUT_STEPS, S1_FADE_OUT_DELAY);
                }
                deferredFades = 0;
            });
            driver.addSequencer(musicSequencer, false);
            stream.setChipWriteObserver(this);
            S1OpenGgfAudioCapture.CaptureIterator.initializeS1MusicPlayback(driver, song);
        }

        @Override
        public void close() {
            stream.close();
        }

        /**
         * S1 {@code FadeOutMusic} (s1.sounddriver.asm:1360-1367): stop the SFX
         * and special-SFX tracks, arm a fade of {@code $28} steps three frames
         * apart, stop the DAC track, and clear the speed-shoes tempo flag.
         * {@code triggerFadeOut} performs the step/delay arming and the DAC
         * stop, so only the two stops and the flag clear are done here.
         */
        private static final int S1_FADE_OUT_STEPS = 0x28;
        private static final int S1_FADE_OUT_DELAY = 3;

        // StopSFX and StopAllSound release sequencers. Do this before entering
        // the driver's fixed-size walk, as in FadeOutMusic (s1.sounddriver.asm:1360-1367).
        private void prepareFlagCommand(int soundId) {
            if (soundId == Sonic1SmpsConstants.CMD_STOP_ALL) {
                // StopAllSound (s1.sounddriver.asm:1461-1482) clears driver state
                // before silencing the channels. A separate StopSFX would restore
                // music voices first. Use the live session's entire stop program.
                stream.stopAll();
                ringSpeaker = 0;
                deferredFades = 0;
                return;
            }
            if (soundId != Sonic1SmpsConstants.CMD_FADE_OUT || driver.firstMusicSequencer() == null) {
                // Do not silently drop unmodelled requests or defer to a retired sequencer.
                throw new IllegalStateException(
                        "S1 driver flag command 0x" + Integer.toHexString(soundId)
                                + " is not modelled in the current parity host state");
            }
            stream.prepareFadeOut();
            deferredFades++;
        }

        // UpdateMusic steps the current fade before dispatch (s1.sounddriver.asm:179-202).
        // Only arm new fades at the dispatch point, after that step.
        private int deferredFades;

        private void submitDispatches(List<Integer> dispatches) {
            for (int requestedSoundId : dispatches) {
                int soundId = requestedSoundId;
                if (soundId >= Sonic1SmpsConstants.CMD_FADE_OUT) {
                    prepareFlagCommand(soundId);
                    continue;
                }
                // Sound_PlaySFX and Sound_PlaySpecial are entry probes, before
                // the 1-up test (s1.sounddriver.asm:978-979, :1118-1119). A
                // restore opens a new window. StopAllSound retires this song.
                dispatchCount++;
                if (driver.firstMusicSequencer() != null && profile.isMusicOverride(song.getId())
                        && profile.smpsStatefulCommandPolicy().suppressesSfxDuringOverride()) {
                    continue;
                }
                if (soundId == 0xB5) {
                    // S1 Sound_PlaySFX substitutes the left-speaker program CE
                    // while v_ring_speaker is zero, then toggles the source-owned
                    // bit for the next ring request (SD:984-991).
                    if (ringSpeaker == 0) {
                        soundId = 0xCE;
                    }
                    ringSpeaker ^= 1;
                }
                AbstractSmpsData sfx = Objects.requireNonNull(loader.loadSfx(soundId),
                        "recorded SFX id is absent from the verified ROM: 0x"
                                + Integer.toHexString(soundId));
                SmpsSequencer sequencer = new SmpsSequencer(sfx, dacData, driver, () -> { },
                        Sonic1SmpsSequencerConfig.CONFIG);
                sequencer.setSampleRate(SAMPLE_RATE);
                sequencer.setSfxMode(true);
                sequencer.setSfxPriority(profile.getSfxPriority(soundId));
                // A recorded id >= NORMAL_ID_MAX+1 came through the probe's
                // Sound_PlaySpecial hook (s1_gameplay_driver_parity_probe.lua),
                // not Sound_PlaySFX -- the ROM dispatches these through a
                // separate routine (s1.sounddriver.asm:1117) with its own
                // admission gates (1-up / fadeout / fadein checks). The id
                // alone disambiguates the two dispatch entries.
                sequencer.setSpecialSfx(profile.isSpecialSfx(soundId));
                sequencer.setFallbackVoiceData(song);
                driver.addSequencer(sequencer, true);
            }
        }

        @Override
        public boolean hasNext() {
            return ordinal < terminalCount;
        }

        @Override
        public AudioParityTick next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            List<Integer> dispatches = dispatchesByOrdinal.getOrDefault(ordinal, List.of());
            submitDispatches(dispatches);
            SmpsSequencer musicSequencer = driver.firstMusicSequencer();
            if (ordinal == 0 && musicSequencer != null) {
                musicSequencer.advanceSamples(0);
            } else {
                // ROM walk order inside one UpdateMusic invocation: music tracks
                // first, SFX tracks after — the driver's sequencer list preserves
                // that order (music added first, SFX in admission order).
                driver.serviceOuterFrame();
            }
            driver.reapCompletedSequencers();
            SmpsSequencer active = driver.firstMusicSequencer();
            var state = active == null ? NO_MUSIC : S1AudioStateNormalizer.normalize(
                    active.captureSnapshot(), contract.assetRange(), contract.f7LoopIndices());
            AudioParityTick tick = new AudioParityTick(ordinal, state.global(), state.tracks(),
                    List.copyOf(writes), dispatches);
            writes.clear();
            ordinal++;
            return tick;
        }

        @Override
        public void onYm2612Write(int port, int register, int value) {
            writes.add(AudioParityChipWrite.ym2612(port, register, value));
        }

        @Override
        public void onPsgWrite(int value) {
            writes.add(AudioParityChipWrite.psg(value));
        }
    }
}
