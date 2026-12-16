package com.openggf.audio;

import com.openggf.audio.presentation.AudioPresentationMixer;
import com.openggf.audio.presentation.ScenePcmSource;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** A hosted act's additive movement voices. No peer ever submits a request to the local driver. */
public final class RemoteMovementAudio implements ScenePcmSource, AutoCloseable {
    static final Set<GameSound> MOVEMENT = Set.of(GameSound.JUMP, GameSound.SKID,
            GameSound.ROLLING, GameSound.SPINDASH_CHARGE, GameSound.SPINDASH_RELEASE);

    private final Object performer;
    private final Map<GameSound, Voice> voices = new EnumMap<>(GameSound.class);
    private final Voice[] channels;
    private final Consumer<RemoteMovementAudio> detach;
    private GameSound local;
    private long step;
    private float volume = 1;
    private boolean closed;

    RemoteMovementAudio(Object performer, Map<GameSound, short[]> clips,
                        Consumer<RemoteMovementAudio> detach) {
        this.performer = performer;
        this.detach = detach;
        clips.forEach((sound, samples) -> voices.put(sound, new Voice(samples)));
        channels = voices.values().toArray(Voice[]::new);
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

    public void play(GameSound sound) {
        Voice voice = voices.get(sound);
        if (voice != null) voice.trigger(step);
    }

    void setVolume(int gain) {
        volume = gain / (float) AudioPresentationMixer.UNITY_GAIN;
    }

    @Override
    public void render(short[] target, int frames) {
        for (Voice voice : channels) {
            voice.mix(target, frames * 2, volume);
        }
    }

    @Override
    public void close() {
        if (closed) return;
        detach.accept(this);
        closed = true;
    }

    /** One retriggerable voice per cue. Coalesce simultaneous attacks and cap hostile traffic. */
    private static final class Voice {
        private static final int MIN_INTERVAL_STEPS = 3;
        private static final float REMOTE_GAIN = 0.65f;
        private static final int CROSSFADE_FRAMES = 96;
        private final MovementDucking ducking = new MovementDucking();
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

        void trigger(long step) {
            if (step < next) return;
            next = step + MIN_INTERVAL_STEPS;
            previous = cursor;
            previousGain = gain;
            gain = REMOTE_GAIN * ducking.trigger(step);
            cursor = 0;
        }

        void mix(short[] target, int count, float volume) {
            int end = Math.min(count, samples.length - cursor);
            for (int i = 0; i < end; i++) {
                float sample = samples[cursor] * gain;
                if (previous < samples.length && cursor < CROSSFADE_FRAMES * 2) {
                    float old = samples[previous++] * previousGain;
                    sample = old + (sample - old) * (cursor / 2) / CROSSFADE_FRAMES;
                }
                cursor++;
                // Only the remote contribution consumes remaining headroom. Never scale local PCM.
                int room = Short.MAX_VALUE - Math.abs((int) target[i]);
                float headroom = Math.max(0, room) / (float) Short.MAX_VALUE;
                target[i] += (short) Math.round(sample * volume * headroom);
            }
        }
    }
}
