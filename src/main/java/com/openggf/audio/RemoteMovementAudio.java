package com.openggf.audio;

import com.openggf.audio.presentation.AudioPresentationMixer;
import com.openggf.audio.presentation.ScenePcmSource;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** A hosted act's additive movement voices. No peer ever submits a request to the local driver. */
public final class RemoteMovementAudio implements ScenePcmSource, AutoCloseable {
    static final Set<GameSound> MOVEMENT = Set.of(GameSound.JUMP, GameSound.SKID,
            GameSound.ROLLING, GameSound.SPINDASH_CHARGE, GameSound.SPINDASH_RELEASE);

    private final Object performer;
    // The relay forwards up to eight nearby streams. Keep their simultaneous attacks separate.
    private static final int VOICES_PER_CUE = 8;
    private final MovementDucking ducking = new MovementDucking();
    private final Map<GameSound, Voice[]> voices = new EnumMap<>(GameSound.class);
    private final Voice[] channels;
    private final float[] block = new float[2048 * 2];
    private final Consumer<RemoteMovementAudio> detach;
    private GameSound local;
    private long step;
    private float volume = 1;
    private boolean closed;

    RemoteMovementAudio(Object performer, Map<GameSound, short[]> clips,
                        Consumer<RemoteMovementAudio> detach) {
        this.performer = performer;
        this.detach = detach;
        clips.forEach((sound, samples) -> {
            Voice[] pool = new Voice[VOICES_PER_CUE];
            Arrays.setAll(pool, ignored -> new Voice(samples));
            voices.put(sound, pool);
        });
        channels = voices.values().stream().flatMap(Arrays::stream).toArray(Voice[]::new);
    }

    public void beginStep() {
        local = null;
        step++;
    }

    void observe(Object player, GameSound sound) {
        if (player == performer && MOVEMENT.contains(sound)) local = sound;
    }

    public GameSound localSound() {
        return local;
    }

    public void play(String player, GameSound sound) {
        Voice[] pool = voices.get(sound);
        if (pool == null || player == null) return;
        Voice selected = pool[0];
        for (Voice voice : pool) {
            if (player.equals(voice.player)) {
                selected = voice;
                break;
            }
            if (voice.next < selected.next) selected = voice;
        }
        if (step < selected.next) return;
        selected.trigger(player, step, ducking.trigger(player, sound, step));
    }

    void setVolume(int gain) {
        volume = gain / (float) AudioPresentationMixer.UNITY_GAIN;
    }

    @Override
    public void render(short[] target, int frames) {
        for (int offset = 0; offset < frames * 2; offset += block.length) {
            int count = Math.min(block.length, frames * 2 - offset);
            Arrays.fill(block, 0, count, 0f);
            int used = 0;
            for (Voice voice : channels) used = Math.max(used, voice.mix(block, count));
            if (used == 0) continue;

            // One stereo gain for the summed voices. Local PCM never passes through the limiter.
            int localPeak = 0;
            float remotePeak = 0;
            for (int i = 0; i < used; i++) {
                localPeak = Math.max(localPeak, Math.abs((int) target[offset + i]));
                remotePeak = Math.max(remotePeak, Math.abs(block[i]));
            }
            if (remotePeak == 0) continue;
            float gain = Math.min(volume, Math.max(0, Short.MAX_VALUE - localPeak) / remotePeak);
            for (int i = 0; i < used; i++) {
                target[offset + i] += (short) Math.round(block[i] * gain);
            }
        }
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (closed) return;
        detach.accept(this);
        closed = true;
    }

    /** Retriggers crossfade within one player's voice, with a short per-voice admission limit. */
    private static final class Voice {
        private static final int MIN_INTERVAL_STEPS = 3;
        private static final float REMOTE_GAIN = 0.65f;
        private static final int CROSSFADE_FRAMES = 96;
        private String player;
        private final short[] samples;
        private int cursor;
        private int previous;
        private float previousGain;
        private long next;
        private float gain;

        Voice(short[] samples) {
            this.samples = samples;
            cursor = samples.length;
        }

        void trigger(String player, long step, float attenuation) {
            this.player = player;
            next = step + MIN_INTERVAL_STEPS;
            previous = cursor;
            previousGain = gain;
            gain = REMOTE_GAIN * attenuation;
            cursor = 0;
        }

        int mix(float[] target, int count) {
            int end = Math.min(count, samples.length - cursor);
            for (int i = 0; i < end; i++) {
                float sample = samples[cursor] * gain;
                if (previous < samples.length && cursor < CROSSFADE_FRAMES * 2) {
                    float old = samples[previous++] * previousGain;
                    sample = old + (sample - old) * (cursor / 2) / CROSSFADE_FRAMES;
                }
                cursor++;
                target[i] += sample;
            }
            return end;
        }
    }
}
