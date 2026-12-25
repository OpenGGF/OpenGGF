// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

/**
 * An old OpenGGF fault, put to work. While its sound engine was young it read a song's drums from the wrong part of the
 * ROM and ran whatever it found there through Sonic 2's sample decoder. Its authors always thought that the racket
 * sounded like Doom's shotgun, so here it is one.
 *
 * <p>The format is the real one: a sample is stored as half bytes, each of which picks a step, and the steps add up.
 * A shot is noise far too loud for it, so the level slams from one end of its range to the other, and the coarse larger
 * steps turn everything after that to grit.
 */
final class Shotgun {
    /** The rate the old engine played its drums at. */
    static final int RATE = 16_000;
    /** What each half byte adds, from Sonic 2's sound driver. */
    private final int[] steps = {0, 1, 2, 4, 8, 16, 32, 64, -128, -1, -2, -4, -8, -16, -32, -64};

    /** The recording as the driver would store it: two four-bit steps in each byte. */
    byte[] recording() {
        RandomGenerator noise = new SplittableRandom(1993);
        byte[] bytes = new byte[RATE * 7 / 10 / 2];
        double value = 0;
        int level = 128;
        for (int i = 0; i < 2 * bytes.length; i++) {
            double time = (double) i / RATE, blast = Math.min(1, 1.6 * Math.exp(-time / 0.085));
            // The rumble outlasts the crack. The pump is a short crack of its own, twice.
            boolean pump = time > 0.42 && time < 0.445 || time > 0.55 && time < 0.585;
            double open = pump ? 0.8 : 0.08 + 0.8 * Math.exp(-time / 0.05);
            value += (noise.nextDouble(-1, 1) - value) * open;
            double wanted = 128 + 300 * value / Math.sqrt(open / (2 - open)) * (pump ? 0.25 : blast);
            int step = nearest(level, wanted);
            level = Math.clamp(level + steps[step], 0, 255);
            bytes[i / 2] |= (byte) (i % 2 == 0 ? step << 4 : step);
        }
        return bytes;
    }

    private int nearest(int level, double wanted) {
        int best = 0;
        for (int i = 1; i < steps.length; i++)
            if (Math.abs(Math.clamp(level + steps[i], 0, 255) - wanted) < Math.abs(Math.clamp(level + steps[best], 0, 255) - wanted)) best = i;
        return best;
    }

    /** What the decoder makes of it. */
    short[] samples() {
        byte[] bytes = recording();
        short[] samples = new short[2 * bytes.length];
        int level = 128;
        for (int i = 0; i < samples.length; i++) {
            level = Math.clamp(level + steps[i % 2 == 0 ? bytes[i / 2] >> 4 & 15 : bytes[i / 2] & 15], 0, 255);
            samples[i] = (short) ((level - 128) * 200);
        }
        return samples;
    }
}
