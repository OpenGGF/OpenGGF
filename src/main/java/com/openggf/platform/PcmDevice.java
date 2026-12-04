package com.openggf.platform;

/** Host device for the shared bounded stereo PCM queue. */
public interface PcmDevice {
    int BUFFER_STEREO_FRAMES = 1024;

    int initialize();

    void enqueue(short[] stereoPcm, int stereoFrames, int sampleRate);

    /** Remaining source frames, excluding the consumed portion of the head buffer. */
    record QueueState(int queuedBuffers, long queuedSourceFrames, boolean playing) { }

    QueueState update();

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
