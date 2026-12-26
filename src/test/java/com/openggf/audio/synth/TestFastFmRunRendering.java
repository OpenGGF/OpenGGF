package com.openggf.audio.synth;

import com.openggf.audio.smps.DacData;
import com.openggf.audio.synth.fast.FastYm2612Dsp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rendering a run of frames must be indistinguishable, in samples and in complete
 * chip state, from rendering the same frames one at a time.
 */
class TestFastFmRunRendering {
    private static final int STRIDE = 128;

    /** What the random register streams lean on, so each mechanism is exercised rather than drowned out. */
    private enum Emphasis { NOTES, LFO, SSG_EG, CHANNEL_THREE_AND_CSM, DAC, EVERYTHING }

    @ParameterizedTest
    @EnumSource(Emphasis.class)
    void runsMatchSingleFramesUnderRandomRegisterStreams(Emphasis emphasis) {
        long nonzero = 0;
        for (int seed = 0; seed < 24; seed++) {
            Random random = new Random(seed * 31L + emphasis.ordinal());
            FastYm2612Dsp single = new FastYm2612Dsp();
            FastYm2612Dsp runs = new FastYm2612Dsp();
            int[] expected = new int[6];
            int[] actual = new int[6 * STRIDE];
            for (int burst = 0; burst < 400; burst++) {
                int writes = random.nextInt(burst == 0 ? 200 : 6);
                for (int i = 0; i < writes; i++) {
                    write(random, emphasis, single, runs);
                }
                int frames = 1 + random.nextInt(random.nextInt(4) == 0 ? STRIDE : 12);
                runs.renderFrames(actual, STRIDE, frames);
                for (int frame = 0; frame < frames; frame++) {
                    single.renderFrame(expected);
                    for (int channel = 0; channel < 6; channel++) {
                        if (expected[channel] != actual[channel * STRIDE + frame]) {
                            assertEquals(expected[channel], actual[channel * STRIDE + frame],
                                    emphasis + " seed " + seed + " burst " + burst + " channel " + channel
                                            + " frame " + frame + " of " + frames);
                        }
                        nonzero += expected[channel] != 0 ? 1 : 0;
                    }
                }
                assertEquals(single, runs, emphasis + " seed " + seed + " burst " + burst + " state");
                assertEquals(single.readStatus(), runs.readStatus());
                if (random.nextInt(20) == 0) {
                    // A rewind restore between runs: continue on a fresh instance.
                    FastYm2612Dsp restored = new FastYm2612Dsp();
                    runs.copyStateTo(restored);
                    runs = restored;
                }
            }
        }
        assertTrue(nonzero > 500_000, "streams must be audible, got " + nonzero);
    }

    @Test
    void chipRunsMatchFrameByFrameChipWithPacedWritesAndDacStream() {
        long nonzero = 0;
        for (int seed = 0; seed < 12; seed++) {
            Random random = new Random(seed);
            FastYm2612Chip single = chip();
            FastYm2612Chip runs = chip();
            List<String> singleWrites = observe(single);
            List<String> runWrites = observe(runs);
            for (int update = 0; update < 120; update++) {
                int writes = random.nextInt(4) == 0 ? random.nextInt(60) : 0;
                for (int i = 0; i < writes; i++) {
                    int[] w = randomWrite(random, Emphasis.EVERYTHING);
                    single.write(w[0], w[1], w[2]);
                    runs.write(w[0], w[1], w[2]);
                }
                if (random.nextInt(6) == 0) {
                    int note = 0x81 + random.nextInt(2);
                    single.write(0, 0x2B, 0x80);
                    runs.write(0, 0x2B, 0x80);
                    single.playDac(note);
                    runs.playDac(note);
                }
                if (random.nextInt(10) == 0) {
                    int channel = random.nextInt(6);
                    boolean mute = random.nextBoolean();
                    int gain = random.nextInt(512);
                    single.setMute(channel, mute);
                    runs.setMute(channel, mute);
                    single.setOutputGain(channel, gain);
                    runs.setOutputGain(channel, gain);
                }
                int frames = 700 + random.nextInt(70);
                int[] left = new int[frames];
                int[] right = new int[frames];
                runs.renderStereo(left, right, frames);
                // One output at a time asks for one or two chip frames, so no run forms.
                int[] expectedLeft = new int[frames];
                int[] expectedRight = new int[frames];
                int[] oneLeft = new int[1];
                int[] oneRight = new int[1];
                for (int i = 0; i < frames; i++) {
                    oneLeft[0] = 0;
                    oneRight[0] = 0;
                    single.renderStereo(oneLeft, oneRight, 1);
                    expectedLeft[i] = oneLeft[0];
                    expectedRight[i] = oneRight[0];
                    nonzero += oneLeft[0] != 0 ? 1 : 0;
                }
                assertArrayEquals(expectedLeft, left, "left, seed " + seed + " update " + update);
                assertArrayEquals(expectedRight, right, "right, seed " + seed + " update " + update);
                assertEquals(single.captureSnapshot(), runs.captureSnapshot(), "snapshot, seed " + seed + " update " + update);
                assertEquals(single.consumeDacSampleEnded(), runs.consumeDacSampleEnded());
                assertEquals(singleWrites, runWrites, "timed writes, seed " + seed + " update " + update);
                singleWrites.clear();
                runWrites.clear();
                if (random.nextInt(8) == 0) {
                    FastYm2612Chip restored = chip();
                    restored.restoreSnapshot(runs.captureSnapshot());
                    for (int channel = 0; channel < 6; channel++) {
                        single.setOutputGain(channel, FmChip.UNITY_GAIN);
                    }
                    runs = restored;
                    runWrites = observe(runs);
                }
            }
        }
        assertTrue(nonzero > 200_000, "streams must be audible, got " + nonzero);
    }

    /** Every write the chip reports, with the cycle it reached the bus. */
    private static List<String> observe(FastYm2612Chip chip) {
        List<String> writes = new ArrayList<>();
        chip.setWriteObserver(new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int register, int value) {
                writes.add(port + ":" + register + "=" + value);
            }
            @Override public void onPsgWrite(int value) { }
            @Override public boolean observesPhysicalWrites() { return true; }
            @Override public void onYm2612BusWrite(long cycle, int port, int value, PhysicalWriteOrigin origin) {
                writes.add(cycle + " " + port + "=" + value + " " + origin);
            }
        });
        return writes;
    }

    private static FastYm2612Chip chip() {
        FastYm2612Chip chip = new FastYm2612Chip(new FastYm2612Dsp());
        chip.setOutputSampleRate(48000.0);
        byte[] samples = new byte[3000];
        new Random(7).nextBytes(samples);
        chip.setDacData(new DacData(Map.of(1, samples, 2, new byte[] {1, 2, 3}),
                Map.of(0x81, new DacData.DacEntry(1, 4), 0x82, new DacData.DacEntry(2, 20))));
        return chip;
    }

    private static void write(Random random, Emphasis emphasis, FastYm2612Dsp first, FastYm2612Dsp second) {
        int[] w = randomWrite(random, emphasis);
        int cycle = random.nextInt(25);
        if (random.nextBoolean()) {
            first.writeRegister(w[0], w[1], w[2], cycle);
            second.writeRegister(w[0], w[1], w[2], cycle);
        } else {
            first.writeRegister(w[0], w[1], w[2]);
            second.writeRegister(w[0], w[1], w[2]);
        }
    }

    private static int[] randomWrite(Random random, Emphasis emphasis) {
        int port = random.nextInt(2);
        int channel = random.nextInt(3);
        int slot = channel + 4 * random.nextInt(4);
        int value = random.nextInt(256);
        if (random.nextInt(4) == 0) {
            return switch (emphasis) {
                case NOTES -> new int[] {0, 0x28, 0xF0 | channel | (port << 2)};
                case LFO -> random.nextBoolean() ? new int[] {0, 0x22, value & 15} : new int[] {port, 0xB4 + channel, value};
                case SSG_EG -> new int[] {port, 0x90 + slot, value & 15};
                case CHANNEL_THREE_AND_CSM -> switch (random.nextInt(4)) {
                    case 0 -> new int[] {0, 0x27, value};
                    case 1 -> new int[] {0, 0x24 + random.nextInt(3), value | 0xC0};
                    default -> new int[] {0, 0xA8 + random.nextInt(7), value};
                };
                case DAC -> random.nextInt(4) == 0 ? new int[] {0, 0x2B, value} : new int[] {0, 0x2A, value};
                case EVERYTHING -> new int[] {0, 0x22 + random.nextInt(10), value};
            };
        }
        boolean ssg = emphasis == Emphasis.SSG_EG || emphasis == Emphasis.EVERYTHING && random.nextInt(50) == 0;
        return switch (random.nextInt(11)) {
            case 0, 1 -> new int[] {0, 0x28, (value & 0xF0) | channel | (port << 2)};
            case 2 -> new int[] {port, 0x30 + slot, value};
            case 3 -> new int[] {port, 0x40 + slot, value & 0x1F};
            case 4 -> new int[] {port, 0x50 + slot, value};
            case 5 -> new int[] {port, 0x60 + slot, value};
            case 6 -> new int[] {port, 0x70 + slot, value & 0x8F};
            case 7 -> new int[] {port, 0x80 + slot, value};
            case 8 -> new int[] {port, 0x90 + slot, ssg ? value & 15 : 0};
            case 9 -> new int[] {port, (random.nextBoolean() ? 0xA4 : 0xA0) + channel, value};
            default -> new int[] {port, (random.nextBoolean() ? 0xB0 : 0xB4) + channel, value};
        };
    }
}
