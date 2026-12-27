package com.openggf.platform;

/**
 * Host device for the shared bounded stereo PCM queue. Report output failures as
 * {@link IllegalStateException} so the sink can retire the device.
 */
public interface PcmDevice {
    int BUFFER_STEREO_FRAMES = 1024;

    int initialize();

    void enqueue(short[] stereoPcm, int stereoFrames, int sampleRate);

    /** Streaming hosts can expose native capacity in frames, including partial writes. */
    record StreamBuffering(int targetFrames, int primeFrames, int minimumWriteFrames) {
        public StreamBuffering {
            if (minimumWriteFrames < 1 || targetFrames < minimumWriteFrames || primeFrames < targetFrames
                    || minimumWriteFrames > BUFFER_STEREO_FRAMES) {
                throw new IllegalArgumentException("invalid PCM stream buffering");
            }
        }
    }

    /** Current route's streaming policy, or null for an indivisible buffer queue. */
    default StreamBuffering streamBuffering() { return null; }

    /** Returns the number of source frames accepted without blocking. */
    default int writeAvailable(short[] stereoPcm, int stereoFrames, int sampleRate) {
        enqueue(stereoPcm, stereoFrames, sampleRate);
        return stereoFrames;
    }

    /** Remaining source frames, excluding the consumed portion of the head buffer. */
    record QueueState(int queuedBuffers, long queuedSourceFrames, boolean playing) { }

    QueueState update();

    /**
     * Stream focus loss retires native PCM and requests the same for the software queue.
     * Return true throughout the interruption and once if it ended between pumps.
     * Accepted frames remain in the consumed coordinate until an explicit flush.
     */
    default boolean discardInterruptedStream() { return false; }

    default boolean supportsPlaybackRate() { return false; }

    default void setPlaybackRate(double ratio) {
        throw new UnsupportedOperationException("Device cannot regulate playback rate");
    }

    /** Sample frames actually consumed since the most recent flush, or -1 if unavailable. */
    default long consumedStereoFrames() { return -1; }

    /** Transitions from playing to an empty stopped source since the most recent flush. */
    default long underrunCount() { return 0; }

    void flush();

    void pause();

    void resume();

    void close();
}
