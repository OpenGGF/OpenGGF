package com.openggf.mods.scene.host.music;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The echo line itself, ROM-free: spacing, sides, swell, ring-out and delay changes. */
class TestPartEcho {
    private static final int RATE = 8000;

    /** Feeds {@code input} (mono, both channels) and returns interleaved wet output. */
    private static double[] run(PartEcho echo, double[] input) {
        double[] wet = new double[input.length * 2];
        for (int i = 0; i < input.length; i++) {
            echo.process(input[i], input[i]);
            wet[i * 2] = echo.wetLeft; wet[i * 2 + 1] = echo.wetRight;
        }
        return wet;
    }

    private static double[] burst(int length, int at) {
        double[] x = new double[length];
        // A short 1 kHz burst, inside the echo's band.
        for (int i = at; i < at + 40; i++) x[i] = 8000 * Math.sin((i - at) * 2 * Math.PI * 1000 / RATE);
        return x;
    }

    private static int loudest(double[] wet, int channel, int from, int to) {
        int best = from; double peak = -1;
        for (int i = from; i < to; i++) if (Math.abs(wet[i * 2 + channel]) > peak) { peak = Math.abs(wet[i * 2 + channel]); best = i; }
        return best;
    }

    private static double energy(double[] wet, int from, int to) {
        double e = 0; for (int i = from * 2; i < to * 2; i++) e += wet[i] * wet[i]; return e;
    }

    @Test void repeatsAlternateSidesAtTheDelayAndFade() {
        PartEcho echo = new PartEcho(RATE);
        echo.configure(800, .5, 1);
        double[] silence = new double[RATE]; run(echo, silence); // let the send swell fully
        double[] wet = run(echo, burst(4000, 0));
        assertEquals(0, energy(wet, 0, 790), 1e-9, "nothing comes back before one delay");
        int first = loudest(wet, 0, 790, 1200), second = loudest(wet, 1, 1590, 2000);
        assertTrue(Math.abs(first - 820) <= 20, "first repeat lands on the left one delay later: " + first);
        assertTrue(Math.abs(second - 1620) <= 20, "second repeat lands on the right two delays later: " + second);
        assertTrue(Math.abs(wet[first * 2]) > Math.abs(wet[first * 2 + 1]), "first repeat leans left");
        assertTrue(Math.abs(wet[second * 2 + 1]) > Math.abs(wet[second * 2]), "second repeat leans right");
        assertTrue(energy(wet, 1590, 2000) < energy(wet, 790, 1200) * .5, "each repeat is quieter than the last");
    }

    @Test void sendSwellsInAndReleaseLetsRepeatsRingOut() {
        PartEcho echo = new PartEcho(RATE);
        echo.configure(400, .5, 1);
        echo.process(0, 0);
        assertTrue(echo.send() > 0 && echo.send() < .01, "the send starts small and swells");
        double[] tone = new double[RATE];
        for (int i = 0; i < tone.length; i++) tone[i] = 8000 * Math.sin(i * 2 * Math.PI * 700 / RATE);
        double[] held = run(echo, tone);
        echo.configure(400, .5, 0);
        double[] after = run(echo, tone);
        assertEquals(0, echo.send(), "released send reaches zero while the part keeps playing");
        // The first delay after release still carries repeats; they then decay towards silence.
        assertTrue(energy(after, 0, 400) > energy(held, RATE - 400, RATE) * .2, "release does not cut ringing repeats");
        assertTrue(energy(after, 3600, 4000) < energy(after, 0, 400) * .01, "repeats fade out");
        double step = 0;
        for (int i = 2; i < after.length; i++) step = Math.max(step, Math.abs(after[i] - after[i - 2]));
        double heldStep = 0;
        for (int i = RATE; i < held.length; i++) heldStep = Math.max(heldStep, Math.abs(held[i] - held[i - 2]));
        assertTrue(step <= heldStep * 1.05, "no step at the release edge beyond the echo's own motion");
    }

    @Test void delayChangeWaitsUntilTheEchoIsSilent() {
        PartEcho echo = new PartEcho(RATE);
        echo.configure(800, .6, 1);
        run(echo, new double[RATE]);
        run(echo, burst(100, 0));
        echo.configure(400, .6, 1); // while repeats ring and the send is up
        double[] wet = run(echo, new double[3000]);
        assertEquals(800, echo.delaySamples(), "the old spacing holds while repeats ring");
        // The burst started 100 frames before this buffer, so its first repeat sits near 720.
        int repeat = loudest(wet, 0, 600, 900);
        assertTrue(Math.abs(repeat - 720) <= 30, "the next repeat keeps the old spacing: " + repeat);
        echo.configure(400, .6, 0);
        run(echo, new double[8 * RATE]);
        assertEquals(400, echo.delaySamples(), "once released and silent, the new delay applies");
        echo.configure(400, .6, 1);
        run(echo, new double[RATE]);
        double[] fresh = run(echo, burst(1000, 0));
        int now = loudest(fresh, 0, 380, 600);
        assertTrue(Math.abs(now - 420) <= 30, "the new spacing is used: " + now);
    }

    @Test void anUnreadRepeatInALongLineIsNotMistakenForSilence() {
        int rate = 48_000, delay = rate * 9 / 10;
        PartEcho echo = new PartEcho(rate);
        echo.configure(delay, .5, 1);
        for (int i = 0; i < rate; i++) echo.process(0, 0); // the send swells fully
        double[] note = new double[rate / 50];
        for (int i = 0; i < note.length; i++) note[i] = 8000 * Math.sin(i * 2 * Math.PI * 1000 / rate);
        for (double v : note) echo.process(v, v);
        echo.configure(delay, .5, 0);
        int fed = note.length;
        for (; fed < rate / 2; fed++) echo.process(0, 0);
        echo.configure(rate / 4, .5, 0); // half a second after the note, before its first repeat
        double peak = 0; int at = -1;
        for (; fed < delay + note.length + rate / 10; fed++) {
            echo.process(0, 0);
            if (Math.abs(echo.wetLeft) > peak) { peak = Math.abs(echo.wetLeft); at = fed; }
        }
        assertTrue(peak > 1000, "the repeat still arrives after a delay change was requested: peak " + peak);
        assertTrue(Math.abs(at - delay) <= note.length + 50, "at the old spacing: " + at);
        for (int i = 0; i < 20 * rate; i++) echo.process(0, 0);
        assertEquals(rate / 4, echo.delaySamples(), "the new delay applies once the line is truly silent");
    }

    @Test void argumentsAreBoundedAndFinite() {
        assertTrue(PartEcho.valid(1, 0, 0, RATE));
        assertTrue(PartEcho.valid(RATE, PartEcho.MAX_FEEDBACK, 1, RATE));
        assertFalse(PartEcho.valid(0, .5, 1, RATE));
        assertFalse(PartEcho.valid(RATE + 1, .5, 1, RATE));
        assertFalse(PartEcho.valid(100, .76, 1, RATE));
        assertFalse(PartEcho.valid(100, -.1, 1, RATE));
        assertFalse(PartEcho.valid(100, .5, 1.01, RATE));
        assertFalse(PartEcho.valid(100, Double.NaN, 1, RATE));
        assertFalse(PartEcho.valid(100, .5, Double.POSITIVE_INFINITY, RATE));
    }
}
