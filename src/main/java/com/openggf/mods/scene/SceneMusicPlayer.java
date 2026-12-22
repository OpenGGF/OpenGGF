package com.openggf.mods.scene;

/** A finite performance. Positions count stereo sample frames, and are negative during lead-in. */
@com.openggf.game.ModApi
public interface SceneMusicPlayer {
    /** Source selector for a cue continuing the selected part at the next render cursor. */
    long PLAYHEAD = Long.MIN_VALUE;
    /**
     * Mix a short enveloped fragment of the selected ROM part into this performance.
     * Source is a song sample or PLAYHEAD; duration is 1..sampleRate/4, rates 0.5..2,
     * gain 0..1 and stereo balance -1..1, all finite. The rate glides linearly.
     * Cues ignore whammy, preserve ROM stereo and do not alter the song clock.
     * Six voices are available; returns false when paused, stopped, exhausted or full,
     * or when PLAYHEAD is requested before the song starts.
     * Pause freezes accepted cues; stop discards them. The finite song tail fades
     * and discards any remaining cues. Unsupported hosts return false
     * without validating cue arguments.
     * @throws IllegalArgumentException if a supporting host receives malformed arguments
     */
    default boolean cuePart(long sourceSample, int durationSamples, double startRate, double endRate,
                            double gain, double pan) { return false; }
    /**
     * Give the selected part a big-venue echo: a bounded stereo feedback delay whose repeats
     * alternate sides and grow darker and quieter as they fade. Backing, cues and the song
     * clock stay unchanged. The echo hears the audible part, so a whammied note repeats as it
     * was played and a muted part feeds nothing while repeats already ringing decay.
     * delaySamples is 1..sampleRate, feedback 0..0.75 and send 0..1, all finite. The host
     * swells the send in over about a third of a second and releases it in under a tenth,
     * so neither edge clicks; send 0 stops feeding the echo and lets earlier repeats ring
     * out. A changed delay applies once the echo is silent (send released to 0 and earlier
     * repeats faded); until then the echo keeps its old spacing. Pause freezes the repeats
     * and stop discards them. The finite song tail fades them with everything else, and
     * they never delay {@link #finished()}. Unsupported hosts ignore the call without
     * validating arguments.
     * @throws IllegalArgumentException if a supporting host receives malformed arguments
     */
    default void setPartEcho(int delaySamples, double feedback, double send) { }
    long samplePosition();
    /** Maps an input timestamp from System.nanoTime's domain onto the audible clock. */
    long samplePositionAt(long monotonicNanos);
    void pause();
    void resume();
    void setPartAudible(boolean audible);
    /** A normalized [0,1] whammy amount; selected part only, backing stays on its clock. */
    void setWhammy(double amount);
    boolean finished();
    boolean paused();
    long underrunCount();
    void stop();
}
