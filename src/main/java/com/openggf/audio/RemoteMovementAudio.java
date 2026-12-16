package com.openggf.audio;

import com.openggf.audio.presentation.AudioPresentationMixer;
import com.openggf.audio.presentation.ScenePcmSource;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A hosted act's additive movement voices. No peer ever submits a request to the local driver. */
public final class RemoteMovementAudio implements ScenePcmSource, AutoCloseable {
    /** Prepared for one act. A scene can temporarily claim all available overlays. */
    public interface Request extends AutoCloseable {
        /** Start a fresh publication step, returning the optional playback mix. */
        RemoteMovementAudio beginStep();
        GameSound localSound();
        @Override void close();
    }

    static final Set<GameSound> MOVEMENT = Set.of(GameSound.JUMP, GameSound.SKID,
            GameSound.ROLLING, GameSound.SPINDASH_CHARGE, GameSound.SPINDASH_RELEASE);

    /** One outgoing cue per step. Its lifetime is the act, independent of the PCM overlay. */
    static final class LocalCues {
        private final Supplier<?> mainPlayer;
        GameSound sound;

        LocalCues(Supplier<?> mainPlayer) {
            this.mainPlayer = mainPlayer;
        }

        void observe(Object player, GameSound cue) {
            if (player != null && MOVEMENT.contains(cue) && player == mainPlayer.get()) sound = cue;
        }

        void observeMain(GameSound cue) {
            if (MOVEMENT.contains(cue) && mainPlayer.get() != null) sound = cue;
        }
    }

    final LocalCues local;
    private final int attackFrames;
    private final float releaseStep;
    private float limiterGain = 1;
    // The relay forwards up to eight nearby streams. Keep their simultaneous attacks separate.
    private static final int VOICES_PER_CUE = 8;
    private final MovementDucking ducking = new MovementDucking();
    private final Map<GameSound, Voice[]> voices = new EnumMap<>(GameSound.class);
    private final Voice[] channels;
    private final float[] block = new float[2048 * 2];
    private final Consumer<RemoteMovementAudio> detach;
    private long step;
    private float volume = 1;
    private volatile boolean closed;

    RemoteMovementAudio(Supplier<?> mainPlayer, Map<GameSound, short[]> clips, int sampleRate,
                        Consumer<RemoteMovementAudio> detach) {
        this(new LocalCues(mainPlayer), clips, sampleRate, detach);
    }

    RemoteMovementAudio(LocalCues local, Map<GameSound, short[]> clips, int sampleRate,
                        Consumer<RemoteMovementAudio> detach) {
        this.local = local;
        attackFrames = Math.max(1, sampleRate / 500);  // 2 ms
        releaseStep = 1f / Math.max(1, sampleRate / 8); // 125 ms
        this.detach = detach;
        clips.forEach((sound, samples) -> {
            Voice[] pool = new Voice[VOICES_PER_CUE];
            Arrays.setAll(pool, ignored -> new Voice(samples));
            voices.put(sound, pool);
        });
        channels = voices.values().stream().flatMap(Arrays::stream).toArray(Voice[]::new);
    }

    public void beginStep() {
        local.sound = null;
        step++;
    }

    public GameSound localSound() {
        return closed ? null : local.sound;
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
        if (closed) return;
        for (int offset = 0; offset < frames * 2; offset += block.length) {
            int count = Math.min(block.length, frames * 2 - offset);
            Arrays.fill(block, 0, count, 0f);
            int used = 0;
            for (Voice voice : channels) used = Math.max(used, voice.mix(block, count));
            mixBlock(target, offset, count, used);
        }
    }

    private void mixBlock(short[] target, int offset, int count, int used) {
        // Look ahead across both channels. Shorten the attack only if a peak would
        // arrive before the ramp could protect it. Never scale the local samples.
        int attack = attackFrames;
        int localPeak = 0;
        float remotePeak = 0;
        for (int i = 0; i < used; i++) {
            int local = Math.abs((int) target[offset + i]);
            float remote = Math.abs(block[i]) * volume;
            localPeak = Math.max(localPeak, local);
            remotePeak = Math.max(remotePeak, remote);
            if (local + remote * limiterGain > Short.MAX_VALUE) {
                attack = Math.min(attack, i / 2 + 1);
            }
        }
        float ceiling = remotePeak == 0 ? 1 : Math.min(1, Math.max(0, Short.MAX_VALUE - localPeak) / remotePeak);
        float attackStep = Math.max(0, limiterGain - ceiling) / attack;
        for (int i = 0; i < used; i += 2) {
            limiterGain = limiterGain > ceiling ? Math.max(ceiling, limiterGain - attackStep)
                    : Math.min(ceiling, limiterGain + releaseStep);
            float gain = volume * limiterGain;
            target[offset + i] += (short) Math.round(block[i] * gain);
            target[offset + i + 1] += (short) Math.round(block[i + 1] * gain);
        }
        limiterGain = Math.min(1, limiterGain + (count - used) / 2 * releaseStep);
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        if (closed) return;
        try {
            detach.accept(this);
        } finally {
            closed = true;
        }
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
        private boolean crossfade;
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
            crossfade = cursor < samples.length;
            previous = cursor;
            previousGain = gain;
            gain = REMOTE_GAIN * attenuation;
            cursor = 0;
        }

        int mix(float[] target, int count) {
            int end = Math.min(count, samples.length - cursor);
            for (int i = 0; i < end; i++) {
                float sample = samples[cursor] * gain;
                if (crossfade && cursor < CROSSFADE_FRAMES * 2) {
                    float old = previous < samples.length ? samples[previous++] * previousGain : 0;
                    sample = old + (sample - old) * (cursor / 2) / CROSSFADE_FRAMES;
                }
                cursor++;
                target[i] += sample;
            }
            return end;
        }
    }
}
