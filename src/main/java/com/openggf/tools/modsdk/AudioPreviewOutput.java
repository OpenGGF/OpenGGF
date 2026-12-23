package com.openggf.tools.modsdk;

import com.openggf.mods.PreparedTrack;

import java.io.IOException;
import java.util.Objects;
import java.util.function.Consumer;

/** Playback sink abstraction for creator audio preview so tests run without an audio device. */
interface AudioPreviewOutput extends AutoCloseable {
    int DEFAULT_SAMPLE_RATE = 48_000;

    int sampleRate();

    void loadAndPlay(PreparedTrack track);

    void replay();

    void stop();

    boolean isPlaying();

    @Override
    void close();

    @FunctionalInterface
    interface Factory {
        AudioPreviewOutput open(Consumer<String> warnings) throws IOException;
    }

    static AudioPreviewOutput silent(int sampleRate) {
        return new SilentAudioPreviewOutput(sampleRate);
    }

    final class SilentAudioPreviewOutput implements AudioPreviewOutput {
        private final int sampleRate;
        private PreparedTrack current;
        private boolean playing;
        private boolean closed;

        SilentAudioPreviewOutput(int sampleRate) {
            if (sampleRate < 8_000 || sampleRate > 192_000) {
                throw new IllegalArgumentException("Sample rate must be in 8000..192000");
            }
            this.sampleRate = sampleRate;
        }

        @Override
        public int sampleRate() {
            return sampleRate;
        }

        @Override
        public synchronized void loadAndPlay(PreparedTrack track) {
            requireOpen();
            Objects.requireNonNull(track, "track");
            if (track.pcm().sampleRate() != sampleRate) {
                throw new IllegalArgumentException("Prepared PCM rate does not match preview output rate");
            }
            current = track;
            playing = true;
        }

        @Override
        public synchronized void replay() {
            requireOpen();
            if (current != null) {
                playing = true;
            }
        }

        @Override
        public synchronized void stop() {
            if (!closed) {
                playing = false;
            }
        }

        @Override
        public synchronized boolean isPlaying() {
            return !closed && playing;
        }

        @Override
        public synchronized void close() {
            closed = true;
            playing = false;
            current = null;
        }

        synchronized PreparedTrack currentTrack() {
            return current;
        }

        private void requireOpen() {
            if (closed) {
                throw new IllegalStateException("Audio preview output is closed");
            }
        }
    }
}
