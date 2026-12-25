// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

/**
 * Nine two-operator FM voices with the register layout and arithmetic described in Yamaha's YM3812 manual, the chip
 * on the sound cards Doom's music was written for. Each operator is a logarithmic sine lookup plus an attenuation,
 * turned back into a level by an exponential table. The music never uses the chip's rhythm mode or timers, so neither
 * exists here. It runs at the output's own sample rate: steps are scaled from the chip's 49,716 Hz.
 */
final class Synth {
    static final int VOICES = 9;
    private static final double CHIP_RATE = 49716;
    /** Attenuation steps of 0.1875 dB; 511 is silence. */
    private static final int SILENT = 511;
    private static final int ATTACK = 0, DECAY = 1, HOLD = 2, RELEASE = 3;
    private static final int SIGN = 1 << 15, FRACTION = 20;
    /** The vibrato and tremolo clocks move on after this many chip samples. */
    private static final int LFO_STEP = 64;

    private static final class Operator {
        int phase, step, envelope = SILENT, stage = RELEASE, fraction, rate;
        int attack, decay, release, sustain, attenuation;
        int multiple, totalLevel, scaling, rates, levels;
        boolean tremolo, vibrato, held, shortens;
        short[] wave;
    }

    private static final class Voice {
        final Operator modulator = new Operator(), carrier = new Operator();
        int number, block, feedback, last, beforeLast;
        boolean additive, on;
    }

    private final Voice[] voices = new Voice[VOICES];
    /** Per waveform and tenth of a turn: log2 attenuation in 1/256ths, with the sign in the top bit. */
    private final short[][] waves = new short[4][1024];
    /** Linear level for an attenuation in 1/256ths of a halving. */
    private final short[] levels = new short[8192];
    private final double scale;
    private double lfo;

    Synth(int sampleRate) {
        scale = CHIP_RATE / sampleRate;
        for (int i = 0; i < levels.length; i++)
            levels[i] = (short) ((int) Math.round(Math.pow(2, (255 - (i & 255)) / 256.0) * 1024) * 2 >> (i >> 8));
        int silence = 0x1000;
        for (int i = 0; i < 1024; i++) {
            int quarter = (i & 256) == 0 ? i & 255 : 255 - (i & 255);
            int sine = (int) Math.round(-Math.log(Math.sin((quarter + 0.5) * Math.PI / 512)) / Math.log(2) * 256);
            waves[0][i] = (short) (i < 512 ? sine : sine | SIGN);
            waves[1][i] = (short) (i < 512 ? sine : silence);
            waves[2][i] = (short) sine;
            waves[3][i] = (short) ((i & 256) == 0 ? sine : silence);
        }
        for (int i = 0; i < VOICES; i++) {
            voices[i] = new Voice();
            voices[i].modulator.wave = voices[i].carrier.wave = waves[0];
        }
    }

    /** Registers 20, 60, 80 and E0: the five bytes that shape an operator, apart from its level. */
    void operator(int voice, boolean carrier, int characteristics, int attackDecay, int sustainRelease, int wave) {
        Voice v = voices[voice];
        Operator op = carrier ? v.carrier : v.modulator;
        op.tremolo = (characteristics & 0x80) != 0;
        op.vibrato = (characteristics & 0x40) != 0;
        op.held = (characteristics & 0x20) != 0;
        op.shortens = (characteristics & 0x10) != 0;
        int m = characteristics & 15;
        op.multiple = m == 0 ? 1 : 2 * (m == 11 ? 10 : m == 13 ? 12 : m == 14 ? 15 : m);
        op.rates = attackDecay << 8 | sustainRelease;
        op.sustain = (sustainRelease >> 4) == 15 ? 31 << 4 : (sustainRelease >> 4) << 4;
        op.wave = waves[wave & 3];
        tune(v, op);
    }

    /** Register 40: key scaling in the top two bits, 0.75 dB steps in the rest. */
    void level(int voice, boolean carrier, int value) {
        Voice v = voices[voice];
        Operator op = carrier ? v.carrier : v.modulator;
        op.scaling = value >> 6 & 3;
        op.totalLevel = (value & 63) << 2;
        tune(v, op);
    }

    /** Register C0. */
    void connection(int voice, int value) {
        voices[voice].additive = (value & 1) != 0;
        voices[voice].feedback = value >> 1 & 7;
    }

    /** Registers A0 and B0: a ten-bit frequency number, the octave above it, and whether the key is down. */
    void frequency(int voice, int value, boolean on) {
        Voice v = voices[voice];
        v.number = value & 1023;
        v.block = value >> 10 & 7;
        tune(v, v.modulator);
        tune(v, v.carrier);
        if (on != v.on) {
            v.on = on;
            key(v.modulator, on);
            key(v.carrier, on);
        }
    }

    private static void key(Operator op, boolean on) {
        if (on) {
            op.phase = 0;
            op.stage = ATTACK;
            op.rate = op.attack;
            // The fastest attacks are instant.
            if (op.attack == Integer.MAX_VALUE) startDecay(op);
        } else {
            op.stage = RELEASE;
            op.rate = op.release;
        }
        op.fraction = 0;
    }

    private static void startDecay(Operator op) {
        op.envelope = 0;
        op.stage = DECAY;
        op.rate = op.decay;
    }

    /** Works out everything that depends on the note: envelope rates and the attenuation of high notes. */
    private void tune(Voice v, Operator op) {
        int code = v.block << 1 | v.number >> 9;
        int faster = op.shortens ? code : code >> 2;
        op.attack = (op.rates >> 12) == 15 || 4 * (op.rates >> 12) + faster >= 60 && (op.rates >> 12) != 0
                ? Integer.MAX_VALUE : rate(op.rates >> 12, faster);
        op.decay = rate(op.rates >> 8 & 15, faster);
        op.release = rate(op.rates & 15, faster);
        if (op.stage == DECAY) op.rate = op.decay;
        else if (op.stage == RELEASE) op.rate = op.release;
        else if (op.stage == ATTACK) op.rate = op.attack == Integer.MAX_VALUE ? 8 << FRACTION : op.attack;
        int slope = 0;
        if (op.scaling != 0 && v.number >> 6 != 0) {
            int octave = (int) Math.ceil(64 + 8 * Math.log((v.number >> 6) / 16.0) / Math.log(2) - 1e-9);
            slope = Math.max(0, octave * 4 - (8 - v.block) * 32) >> (op.scaling == 1 ? 1 : op.scaling == 2 ? 2 : 0);
        }
        op.attenuation = op.totalLevel + slope;
    }

    /** Envelope steps per output sample, in 2^-FRACTION: each rate step of four doubles the speed. */
    private int rate(int rate, int faster) {
        if (rate == 0) return 0;
        int r = Math.min(63, 4 * rate + faster);
        int within = r >= 60 ? 0 : r & 3;
        return (int) (((long) (4 + within) << (r >> 2)) * scale * (1 << FRACTION - 15));
    }

    /** Adds {@code count} samples. One voice at full level reaches about 4,084. */
    void render(int[] out, int at, int count) {
        while (count > 0) {
            // Vibrato and tremolo hold still for a run of samples.
            int run = Math.min(count, LFO_STEP);
            int tremoloAt = (int) (lfo / LFO_STEP) % 210;
            int tremolo = (tremoloAt < 105 ? tremoloAt : 210 - tremoloAt) >> 4;
            int vibratoAt = (int) (lfo / 1024) & 7;
            for (Voice v : voices) {
                if (v.carrier.envelope >= SILENT && v.carrier.stage == RELEASE
                        && (!v.additive || v.modulator.envelope >= SILENT && v.modulator.stage == RELEASE)) continue;
                pitch(v, v.modulator, vibratoAt);
                pitch(v, v.carrier, vibratoAt);
                render(v, out, at, run, tremolo);
            }
            // Both cycles fit in this, so the count never loses precision.
            lfo = (lfo + run * scale) % (210 * LFO_STEP * 8192);
            at += run;
            count -= run;
        }
    }

    private void pitch(Voice v, Operator op, int vibratoAt) {
        int number = v.number;
        if (op.vibrato && (vibratoAt & 3) != 0) {
            int depth = (number >> 7) >> ((vibratoAt & 1) != 0 ? 2 : 1);
            number += vibratoAt < 4 ? depth : -depth;
        }
        // number * 2^(block - 20) * chip rate, times the multiple held in halves, as a fraction of 2^32.
        op.step = (int) (long) (((long) number << v.block + 11) * op.multiple * scale);
    }

    private void render(Voice v, int[] out, int at, int count, int tremolo) {
        Operator m = v.modulator, c = v.carrier;
        int mFixed = m.attenuation + (m.tremolo ? tremolo : 0), cFixed = c.attenuation + (c.tremolo ? tremolo : 0);
        int last = v.last, before = v.beforeLast, shift = 9 - v.feedback;
        boolean feedback = v.feedback != 0, additive = v.additive;
        for (int i = at; i < at + count; i++) {
            if ((m.fraction += m.rate) >= 1 << FRACTION) advance(m);
            if ((c.fraction += c.rate) >= 1 << FRACTION) advance(c);
            int modulation = feedback ? last + before >> shift : 0;
            before = last;
            last = sample(m, modulation, mFixed);
            out[i] += additive ? last + sample(c, 0, cFixed) : sample(c, last, cFixed);
            m.phase += m.step;
            c.phase += c.step;
        }
        v.last = last;
        v.beforeLast = before;
    }

    private int sample(Operator op, int modulation, int fixed) {
        int wave = op.wave[(op.phase >>> 22) + modulation & 1023];
        int level = levels[(wave & 0x1fff) + (Math.min(SILENT, op.envelope + fixed) << 3) & 8191];
        return wave < 0 ? -level : level;
    }

    private static void advance(Operator op) {
        int steps = op.fraction >> FRACTION;
        op.fraction &= (1 << FRACTION) - 1;
        while (steps-- > 0) {
            switch (op.stage) {
                case ATTACK -> {
                    op.envelope -= (op.envelope >> 3) + 1;
                    if (op.envelope <= 0) {
                        startDecay(op);
                        return;
                    }
                }
                case DECAY -> {
                    if (op.envelope < op.sustain) op.envelope++;
                    if (op.envelope >= op.sustain) {
                        op.stage = op.held ? HOLD : RELEASE;
                        op.rate = op.held ? 0 : op.release;
                        return;
                    }
                }
                case RELEASE -> op.envelope = Math.min(SILENT, op.envelope + 1);
                default -> { return; }
            }
        }
    }
}
