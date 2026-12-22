package com.openggf.mods.scene.host.music;

/**
 * A bounded stereo feedback echo for the selected part's residual only.
 *
 * <p>Repeats alternate sides (a ping-pong pair of delay lines) and pass a gentle band-pass in
 * the feedback path, so each one is quieter, darker and thinner than the last, like a hall
 * answering back. The creator chooses the delay, feedback and send; this owner smooths the send
 * so switching on swells in and switching off lets the repeats already in the lines ring out.
 * Both lines are allocated once, at construction; {@link #process} allocates nothing.
 *
 * <p>Control calls come from the scene thread and {@link #process} runs on the audio
 * thread. Each control value is a single volatile write, read once per rendered frame.
 */
final class PartEcho {
    static final double MAX_FEEDBACK = .75;
    /** Seconds for the send to swell from silence to full, and to release back to silence. */
    private static final double SWELL_SECONDS = .35, RELEASE_SECONDS = .08;
    /** Repeats below this many PCM units are inaudible; the lines are then treated as empty. */
    private static final double QUIET = .5;
    private final float[] left, right;
    private final int sampleRate;
    private final double swellStep, releaseStep, lowPass, highPass;
    private volatile int requestedDelay;
    private volatile double requestedFeedback, requestedSend;
    private int write, delay;
    /** Consecutive frames whose writes into both lines were inaudible. */
    private int quietFrames;
    private double send, feedback;
    private double lowLeft, lowRight, bassLeft, bassRight;
    /** The last processed frame's wet output, read by the caller after {@link #process}. */
    double wetLeft, wetRight;

    PartEcho(int sampleRate) {
        this.sampleRate = sampleRate;
        left = new float[sampleRate];
        right = new float[sampleRate];
        swellStep = 1.0 / Math.max(1, sampleRate * SWELL_SECONDS);
        releaseStep = 1.0 / Math.max(1, sampleRate * RELEASE_SECONDS);
        // One-pole coefficients: repeats lose air above ~5 kHz and boom below ~120 Hz.
        lowPass = Math.exp(-2 * Math.PI * 5000.0 / sampleRate);
        highPass = Math.exp(-2 * Math.PI * 120.0 / sampleRate);
    }

    static boolean valid(int delaySamples, double feedback, double send, int sampleRate) {
        return delaySamples >= 1 && delaySamples <= sampleRate
                && Double.isFinite(feedback) && feedback >= 0 && feedback <= MAX_FEEDBACK
                && Double.isFinite(send) && send >= 0 && send <= 1;
    }

    void configure(int delaySamples, double feedback, double send) {
        requestedDelay = delaySamples;
        requestedFeedback = feedback;
        requestedSend = send;
    }

    /** Feeds one frame of the selected part's residual and leaves the echo in {@link #wetLeft}/{@link #wetRight}. */
    void process(double inLeft, double inRight) {
        int wanted = requestedDelay;
        if (wanted != delay) {
            // Moving the read tap under ringing repeats would click or drop an unread repeat.
            // The lines are silent only once a whole delay's worth of writes has been inaudible.
            if (delay == 0 || send == 0 && quietFrames >= delay) {
                java.util.Arrays.fill(left, 0); java.util.Arrays.fill(right, 0);
                lowLeft = lowRight = bassLeft = bassRight = 0;
                delay = wanted; write = 0; quietFrames = 0;
            }
        }
        if (delay == 0) { wetLeft = wetRight = 0; return; }
        double goal = requestedSend;
        send += Math.max(-releaseStep, Math.min(swellStep, goal - send));
        feedback += Math.max(-releaseStep, Math.min(releaseStep, requestedFeedback - feedback));
        int read = write - delay;
        if (read < 0) read += left.length;
        double outLeft = left[read], outRight = right[read];
        double feed = (inLeft + inRight) * .5 * send;
        // Ping-pong: the left line hears the dry part and the right line's repeats; the right hears the left's.
        double intoLeft = band(feed + outRight * feedback, true);
        double intoRight = band(outLeft * feedback, false);
        left[write] = (float) intoLeft;
        right[write] = (float) intoRight;
        if (++write == left.length) write = 0;
        // Each repeat keeps a little of the other side, so no repeat sits hard in one ear.
        wetLeft = outLeft + outRight * .3;
        wetRight = outRight + outLeft * .3;
        quietFrames = Math.abs(intoLeft) < QUIET && Math.abs(intoRight) < QUIET
                ? Math.min(quietFrames + 1, left.length) : 0;
    }

    private double band(double value, boolean leftLine) {
        if (leftLine) {
            lowLeft = value + (lowLeft - value) * lowPass;
            bassLeft = lowLeft + (bassLeft - lowLeft) * highPass;
            return flush(lowLeft - bassLeft);
        }
        lowRight = value + (lowRight - value) * lowPass;
        bassRight = lowRight + (bassRight - lowRight) * highPass;
        return flush(lowRight - bassRight);
    }

    /** Long ring-outs would otherwise crawl through subnormal floats, which some CPUs process slowly. */
    private static double flush(double value) { return Math.abs(value) < 1e-9 ? 0 : value; }

    int delaySamples() { return delay; }
    double send() { return send; }
    int sampleRate() { return sampleRate; }
}
