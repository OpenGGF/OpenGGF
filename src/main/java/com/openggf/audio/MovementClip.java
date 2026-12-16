package com.openggf.audio;

import com.openggf.audio.session.OwnedSmpsAudioStream;
import com.openggf.audio.session.SmpsDriverSessionConfiguration;
import com.openggf.audio.session.SmpsPhysicalDevice;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsConfigBinding;
import com.openggf.audio.smps.SmpsCoordFlagHandlerOwner;
import com.openggf.audio.smps.SmpsCoordFlagRuntimeState;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/** Prepare a bounded stereo one-shot at level load, using a private paced SMPS session. */
final class MovementClip {
    private MovementClip() { }

    // Stock movement sounds are finite. Bound work even if a replacement cue loops.
    private static final int MAX_SECONDS = 8;

    /** Retain only the current source's PCM. Each act gets fresh cursors and envelopes. */
    static final class Cache {
        private record Key(int rate, SmpsSequencer.Region region, Map<GameSound, Integer> ids) {}
        // A reset restarts generation numbering. Compare the published cartridge and profile
        // as well, without keeping an old world or its cartridge alive.
        private WeakReference<Object> source;
        private WeakReference<GameAudioProfile> profileRef;
        private Key key;
        private long sourceGeneration = -1;
        private Map<GameSound, short[]> clips;

        Map<GameSound, short[]> prepare(Object sourceIdentity, long generation, int rate, SmpsSequencer.Region region,
                                       Map<GameSound, Integer> sounds, GameAudioProfile profile,
                                       SmpsLoader loader, DacData dac) {
            var ids = new EnumMap<GameSound, Integer>(GameSound.class);
            if (sounds != null && loader != null) {
                for (GameSound sound : RemoteMovementAudio.MOVEMENT) {
                    Integer id = sounds.get(sound);
                    if (id != null) ids.put(sound, id);
                }
            }
            var requested = new Key(rate, region, ids);
            if (!requested.equals(key) || !source.refersTo(sourceIdentity) || !profileRef.refersTo(profile)
                    || (sourceGeneration >= 0 && sourceGeneration != generation)) {
                var prepared = new EnumMap<GameSound, short[]>(GameSound.class);
                for (var entry : ids.entrySet()) {
                    try {
                        prepared.put(entry.getKey(), render(profile, loader, dac, entry.getValue(), rate, region));
                    } catch (RuntimeException failure) {
                        throw new IllegalStateException("Cannot prepare movement cue " + entry.getKey(), failure);
                    }
                }
                clips = prepared;
                source = new WeakReference<>(sourceIdentity);
                profileRef = new WeakReference<>(profile);
                key = requested;
            }
            sourceGeneration = generation;
            return clips;
        }

        void resetGeneration() {
            sourceGeneration = -1;
        }

        void clear() {
            key = null;
            clips = null;
        }
    }

    private static short[] render(GameAudioProfile profile, SmpsLoader loader, DacData dac,
                                  int id, int rate, SmpsSequencer.Region region) {
        var data = loader.loadSfx(id);
        if (data == null) return new short[0];
        String game = profile.presentationGameId();
        var handlers = new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState());
        profile.configurePresentationCoordFlagHandlers(handlers);
        var base = profile.getSequencerConfig();
        var config = SmpsConfigBinding.bind(base,
                () -> base.getCoordFlagHandler() == null ? null : handlers.handlerFor(game));
        try (var stream = new OwnedSmpsAudioStream(game, 0,
                new SmpsPhysicalDevice.Settings(rate, false), profile.smpsPhysicalPolicy(),
                ChipWriteObserver.NONE, new SmpsDriverSessionConfiguration(profile.smpsStatefulCommandPolicy(), region))) {
            var driver = stream.logicalDriver();
            var seq = new SmpsSequencer(data, dac, driver, () -> { }, config);
            seq.setSampleRate(rate);
            seq.setSfxMode(true);
            driver.addSequencer(seq, true);
            int hz = (int) region.frameRate;
            short[] samples = new short[rate * 2];
            short[] packet = new short[((rate + hz - 1) / hz) * 2];
            int frames = 0;
            for (int tick = 1; tick <= MAX_SECONDS * hz && !driver.isComplete(); tick++) {
                int count = tick * rate / hz - frames;
                if ((frames + count) * 2 > samples.length) {
                    samples = Arrays.copyOf(samples, samples.length * 2);
                }
                stream.serviceAndRenderFrame(packet, count);
                System.arraycopy(packet, 0, samples, frames * 2, count * 2);
                frames += count;
            }
            // Logical completion can leave a nonzero chip output. Fade the last 5 ms to silence.
            int fade = Math.min(frames, rate / 200);
            for (int i = 0; i < fade; i++) {
                int left = (frames - 1 - i) * 2;
                samples[left] = (short) (samples[left] * i / fade);
                samples[left + 1] = (short) (samples[left + 1] * i / fade);
            }
            return Arrays.copyOf(samples, frames * 2);
        }
    }
}
