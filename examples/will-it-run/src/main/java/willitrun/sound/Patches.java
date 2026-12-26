// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.sound;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GENMIDI's instruments, written for the two-operator YM3812, as voices for the Mega Drive's four-operator YM2612 and
 * volume envelopes for its PSG.
 *
 * <p>The chips are cousins: levels, sustain levels and feedback use the same units, and a rate is the same speed six
 * steps further on. The YM2612 only has sine waves. The two operators an instrument leaves over play the strongest
 * overtones of the YM3812's other waves instead.
 */
final class Patches {
    /** A voice, how far below the note the channel is tuned, and the furthest its volume can be turned down. */
    record Voice(int id, int divisor, int quietest) { }

    /** Harmonics of each YM3812 wave and how far they lie below a full sine, in 0.75 dB steps. */
    private final int[][] harmonics = {{1, 0}, {1, 8, 2, 18, 4, 37}, {2, 10, 4, 28, 6, 38}, {2, 9, 4, 20, 6, 25}};
    private final MusicPlayer player;
    private final byte[] bank;
    /** Key scaling is rounded to this many level steps, so that one voice serves a range of notes. */
    private final int coarse;
    private final Map<String, Voice> known = new LinkedHashMap<>();
    private final Map<String, Integer> ids = new LinkedHashMap<>();
    private final ByteArrayOutputStream voices = new ByteArrayOutputStream();
    private final List<byte[]> envelopes = new ArrayList<>();
    private final Map<Integer, Integer> envelopeIds = new LinkedHashMap<>();

    Patches(MusicPlayer player, byte[] bank, int coarse) {
        this.player = player;
        this.bank = bank;
        this.coarse = coarse;
    }

    /** 25 bytes each. */
    byte[] voices() { return voices.toByteArray(); }
    int voiceCount() { return ids.size(); }
    List<byte[]> envelopes() { return envelopes; }

    static double hertz(int frequency) { return (frequency & 1023) * 49716.0 / (1 << 20 - (frequency >> 10)); }

    /** The pitch of an instrument's first part. */
    double hertz(int instrument, int key, int bend) {
        return hertz(player.frequency(instrument, 0, player.note(instrument, key), bend));
    }

    /** What key scaling takes off the first part's level, in 0.75 dB steps. */
    int scaling(int instrument, int key) {
        int frequency = player.frequency(instrument, 0, player.note(instrument, key), 0);
        return slope(bank[MusicPlayer.part(instrument, 0) + 11] >> 6 & 3, frequency);
    }

    private static int slope(int scaling, int frequency) {
        int number = (frequency & 1023) >> 6, block = frequency >> 10;
        if (scaling == 0 || number == 0) return 0;
        double octaves = Math.log(number / 16.0) / Math.log(2) + block;
        return Math.max(0, (int) Math.round(octaves * (scaling == 1 ? 4 : scaling == 2 ? 2 : 8)));
    }

    private static final class Operator {
        int multiple, level = 127, attack = 31, decay, fade, sustain, release = 15, scaling, detune;
        boolean carrier;
    }

    /** One YM3812 operator, or null when the YM2612 cannot reach that harmonic of the channel's note. */
    private Operator operator(int at, int level, int factor, int wave, int harmonic, boolean carrier) {
        int[] parts = harmonics[wave];
        if (2 * harmonic >= parts.length) return null;
        int characteristics = bank[at] & 255, attackDecay = bank[at + 1] & 255, sustainRelease = bank[at + 2] & 255;
        int m = characteristics & 15;
        // In halves, like the chip's own zero setting.
        int multiple = (m == 0 ? 1 : 2 * (m == 11 ? 10 : m == 13 ? 12 : m == 14 ? 15 : m)) * factor * parts[2 * harmonic];
        if (multiple > 1 && multiple % 2 != 0 || multiple > 30 && (harmonic > 0 || factor > 1)) return null;
        Operator op = new Operator();
        op.multiple = Math.min(15, multiple / 2);
        // A modulator's own overtones add to its effect, which makes up for the weaker first harmonic.
        int lost = carrier ? parts[2 * harmonic + 1] : wave == 0 || wave == 1 ? 0 : 6;
        op.level = Math.min(127, level + lost);
        op.attack = faster(attackDecay >> 4);
        op.decay = faster(attackDecay & 15);
        op.sustain = sustainRelease >> 4;
        op.release = Math.min(15, (sustainRelease & 15) + 1);
        // A note that is not held fades on at its release rate.
        op.fade = (characteristics & 0x20) != 0 ? 0 : faster(sustainRelease & 15);
        op.scaling = (characteristics & 0x10) != 0 ? 2 : 0;
        op.carrier = carrier;
        return op;
    }

    private static int faster(int rate) { return rate == 0 ? 0 : Math.min(31, 2 * rate + 3); }

    /** The YM2612 voice for a note. {@code level} is how far the note itself is turned down. */
    Voice voice(int instrument, int key, int level) {
        boolean two = (player.flags(instrument) & MusicPlayer.DOUBLE_VOICE) != 0;
        int note = player.note(instrument, key);
        int[] frequency = {player.frequency(instrument, 0, note, 0), player.frequency(instrument, 1, note, 0)};
        int own = scaling(instrument, key);
        // Everything that varies with the note: scaling of the other three operators, and levels held up by their own.
        int[] levels = new int[4];
        for (int part = 0; part < (two ? 2 : 1); part++) {
            int at = MusicPlayer.part(instrument, part), set = bank[at + 5] & 63;
            boolean additive = (bank[at + 6] & 1) != 0;
            int modulator = slope(bank[at + 4] >> 6 & 3, frequency[part]);
            if (additive) modulator += Math.max(set, level) - level - own;
            levels[2 * part] = (additive ? 0 : set) + Math.max(0, round(modulator));
            levels[2 * part + 1] = part == 0 ? 0 : Math.max(0, round(slope(bank[at + 11] >> 6 & 3, frequency[part]) - own));
        }
        // How the second part's pitch relates to the first differs only where notes wrap at the ends of the range.
        double ratio = two ? hertz(frequency[1]) / hertz(frequency[0]) : 1;
        String name = instrument + " " + Arrays.toString(levels) + " " + Math.round(12 * Math.log(ratio) / Math.log(2));
        return known.computeIfAbsent(name, unused -> build(instrument, two, levels, ratio));
    }

    private int round(int level) { return Math.floorDiv(level + coarse / 2, coarse) * coarse; }

    private Voice build(int instrument, boolean two, int[] levels, double ratio) {
        int[] at = {MusicPlayer.part(instrument, 0), MusicPlayer.part(instrument, 1)}, factor = {1, 1};
        if (two) {
            // The channel is tuned to a note that both parts are whole multiples of.
            double best = 0.5;
            for (int a = 1; a <= 4; a++) for (int b = 1; b <= 6; b++) {
                double error = Math.abs(Math.log(ratio * a / b) / Math.log(2));
                if (error < best - 0.02 && reaches(at[0], a) && reaches(at[1], b)) {
                    best = error;
                    factor[0] = a;
                    factor[1] = b;
                }
            }
        }
        Operator[] ops = new Operator[4];
        int algorithm, feedback, first = 0;
        boolean[] additive = {(bank[at[0] + 6] & 1) != 0, (bank[at[1] + 6] & 1) != 0};
        if (!two && !additive[0]) {
            // One modulator bends the carrier and up to two of its overtones.
            algorithm = 5;
            ops[0] = modulator(at[0], levels[0], factor[0]);
            for (int i = 0; i < 3; i++) ops[1 + i] = carrier(at[0], levels[1], factor[0], i);
        } else if (!two) {
            algorithm = 7;
            for (int i = 0; i < 2; i++) {
                ops[2 * i] = operator(at[0], levels[0], factor[0], bank[at[0] + 3] & 3, i, true);
                ops[2 * i + 1] = carrier(at[0], levels[1], factor[0], i);
            }
        } else {
            // Only the first operator has feedback, so the part that needs it most goes there.
            if (additive[0] != additive[1]) first = additive[0] ? 1 : 0;
            else first = (bank[at[1] + 6] >> 1 & 7) > (bank[at[0] + 6] >> 1 & 7) ? 1 : 0;
            algorithm = additive[first] ? 7 : additive[1 - first] ? 6 : 4;
            for (int i = 0; i < 2; i++) {
                int part = i == 0 ? first : 1 - first;
                ops[2 * i] = additive[part]
                        ? operator(at[part], levels[2 * part], factor[part], bank[at[part] + 3] & 3, 0, true)
                        : modulator(at[part], levels[2 * part], factor[part]);
                ops[2 * i + 1] = carrier(at[part], levels[2 * part + 1], factor[part], 0);
            }
            int cents = (int) Math.round(1200 * Math.log(ratio * factor[0] / factor[1]) / Math.log(2));
            if (Math.abs(cents) > 1) {
                int detune = Math.min(3, 1 + Math.abs(cents) / 5) | (cents > 0 == (first == 0) ? 0 : 4);
                for (int i = 2; i < 4; i++) if (ops[i] != null) ops[i].detune = detune;
            }
        }
        feedback = bank[at[first] + 6] >> 1 & 7;
        if (!additive[first] && (bank[at[first] + 3] & 3) != 0 && (bank[at[first] + 10] & 3) != 0) {
            // Two bent waves together are brighter than three harmonics. This is the closest match, octave by octave.
            feedback = Math.min(7, feedback + 1);
            if (ops[0] != null) ops[0].level = Math.max(0, ops[0].level - 4);
        }
        byte[] voice = new byte[25];
        voice[0] = (byte) (feedback << 3 | algorithm);
        int loudest = 0;
        for (int i = 0; i < 4; i++) {
            Operator op = ops[i] == null ? new Operator() : ops[i];
            voice[1 + i] = (byte) (op.detune << 4 | op.multiple);
            voice[5 + i] = (byte) (op.scaling << 6 | op.attack);
            voice[9 + i] = (byte) op.decay;
            voice[13 + i] = (byte) op.fade;
            voice[17 + i] = (byte) (op.sustain << 4 | op.release);
            voice[21 + i] = (byte) (op.level | (op.carrier ? 0x80 : 0));
            if (op.carrier) loudest = Math.max(loudest, op.level);
        }
        int id = ids.computeIfAbsent(Arrays.toString(voice), unused -> {
            voices.writeBytes(voice);
            return ids.size();
        });
        return new Voice(id, factor[0], 127 - loudest);
    }

    private boolean reaches(int at, int factor) {
        return operator(at, 0, factor, bank[at + 3] & 3, 0, false) != null && operator(at + 7, 0, factor, bank[at + 10] & 3, 0, true) != null;
    }

    private Operator modulator(int at, int level, int factor) { return operator(at, level, factor, bank[at + 3] & 3, 0, false); }

    private Operator carrier(int at, int level, int factor, int harmonic) {
        return operator(at + 7, level, factor, bank[at + 10] & 3, harmonic, true);
    }

    /** The PSG has no envelopes, so the driver turns a square wave down frame by frame, in 2 dB steps. One-based. */
    int envelope(int instrument) {
        return envelopeIds.computeIfAbsent(instrument, unused -> {
            byte[] shape = shape(MusicPlayer.part(instrument, 0) + 7);
            for (int i = 0; i < envelopes.size(); i++) if (Arrays.equals(envelopes.get(i), shape)) return i + 1;
            envelopes.add(shape);
            return envelopes.size();
        });
    }

    private byte[] shape(int at) {
        int attack = bank[at + 1] >> 4 & 15, decay = bank[at + 1] & 15, fade = bank[at + 2] & 15;
        double sustain = (bank[at + 2] >> 4 & 15) * 3, level = attack == 15 ? 0 : 96;
        boolean held = (bank[at] & 0x20) != 0, rising = attack != 15;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (out.size() < 240) {
            if (rising) {
                // Each step closes an eighth of the gap.
                level *= Math.pow(0.875, speed(attack) / 0.1875 / 60);
                if (level < 1) {
                    level = 0;
                    rising = false;
                }
            }
            out.write((int) Math.min(15, Math.round(level / 2)));
            if (rising) continue;
            if (level < sustain) level = Math.min(sustain, level + speed(decay) / 60);
            else if (held || level >= 30) break;
            else level += speed(fade) / 60;
        }
        out.write(0x81);
        return out.toByteArray();
    }

    /** Decibels a second in the middle of the keyboard. */
    private static double speed(int rate) {
        if (rate == 0) return 0;
        int r = Math.min(60, 4 * rate + 2);
        return 49716.0 * (4 + (r & 3)) * (1 << (r >> 2)) / 32768 * 0.1875;
    }
}
