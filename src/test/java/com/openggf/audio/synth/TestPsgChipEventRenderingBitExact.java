package com.openggf.audio.synth;

import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pins the PSG's PCM output and generator state across randomised register
 * traffic, so a change to how {@link PsgChip#renderStereo} advances the
 * generators cannot alter a single sample.
 *
 * <p>The golden digests were recorded from the per-tick generator loop that
 * preceded event-skipping (commit {@code 3e9c87d586}). Each scenario covers
 * both chip types, tone periods 0/1/2/large, every noise control value
 * (periodic and white, fixed rates and the tone-2 link with tone 2 at
 * 0/1/small/max), attenuation, mute and panning changes, render lengths from
 * one sample to a full frame, and a snapshot restored into a second chip that
 * must continue identically.
 */
class TestPsgChipEventRenderingBitExact {

    private static final long[] SEEDS = {1L, 2L, 3L, 0x5E6AL, 0xC0FFEEL, 77L};

    // Golden digests: integrated @44100, integrated @53267, discrete @44100.
    private static final long[][] GOLDEN = {
            {0xC13A3A34L, 0xD2A50DD2L, 0x4D6FDD9DL},
            {0x9831E6CFL, 0x38AB97ADL, 0xEED18C5DL},
            {0x144927F5L, 0x3CED9FD0L, 0xA26B5B15L},
            {0x94DBA3D5L, 0x60480234L, 0xC552C11FL},
            {0x43388357L, 0x7CBEB3D0L, 0x8D053F71L},
            {0xD5BD042DL, 0x0BC6F847L, 0x213D5BE1L},
    };

    @Test
    void randomisedTrafficMatchesPerTickGoldenOutput() {
        StringBuilder actual = new StringBuilder();
        boolean mismatch = false;
        for (int s = 0; s < SEEDS.length; s++) {
            long[] row = {
                    digest(SEEDS[s], 44100.0, PsgChip.ChipType.INTEGRATED),
                    digest(SEEDS[s], 53267.0, PsgChip.ChipType.INTEGRATED),
                    digest(SEEDS[s], 44100.0, PsgChip.ChipType.DISCRETE),
            };
            actual.append(String.format("{0x%08XL, 0x%08XL, 0x%08XL},%n", row[0], row[1], row[2]));
            for (int i = 0; i < row.length; i++) {
                mismatch |= row[i] != GOLDEN[s][i];
            }
        }
        assertEquals(false, mismatch, "PSG digests changed:\n" + actual);
    }

    private static long digest(long seed, double sampleRate, PsgChip.ChipType type) {
        Random random = new Random(seed);
        PsgChip chip = new PsgChip(sampleRate, type);
        PsgChip twin = null;
        CRC32 crc = new CRC32();
        int[] left = new int[2048];
        int[] right = new int[2048];
        int[] twinLeft = new int[2048];
        int[] twinRight = new int[2048];
        for (int step = 0; step < 900; step++) {
            int writes = random.nextInt(4);
            for (int w = 0; w < writes; w++) {
                int value = nextWrite(random);
                chip.write(value);
                if (twin != null) {
                    twin.write(value);
                }
            }
            int roll = random.nextInt(100);
            if (roll < 3) {
                int ch = random.nextInt(4);
                boolean mute = random.nextBoolean();
                chip.setMute(ch, mute);
                if (twin != null) {
                    twin.setMute(ch, mute);
                }
            } else if (roll < 5) {
                int panning = random.nextInt(256);
                chip.configure(100, panning);
                if (twin != null) {
                    twin.configure(100, panning);
                }
            } else if (roll < 7 && twin == null) {
                // Fork a twin from a snapshot; from here both must agree.
                twin = new PsgChip(sampleRate, type);
                twin.write(0x9F);
                twin.renderStereo(new int[17], new int[17], 17);
                twin.restoreSnapshot(chip.captureSnapshot());
            } else if (roll < 8) {
                chip.reset();
                if (twin != null) {
                    twin.reset();
                }
            }
            int len = switch (random.nextInt(5)) {
                case 0 -> 1 + random.nextInt(3);
                case 1 -> 1 + random.nextInt(64);
                case 2 -> 735;
                case 3 -> 1 + random.nextInt(2048);
                default -> 800 + random.nextInt(100);
            };
            java.util.Arrays.fill(left, 0, len, 0);
            java.util.Arrays.fill(right, 0, len, 0);
            chip.renderStereo(left, right, len);
            for (int i = 0; i < len; i++) {
                update(crc, left[i]);
                update(crc, right[i]);
            }
            if (twin != null) {
                java.util.Arrays.fill(twinLeft, 0, len, 0);
                java.util.Arrays.fill(twinRight, 0, len, 0);
                twin.renderStereo(twinLeft, twinRight, len);
                for (int i = 0; i < len; i++) {
                    if (twinLeft[i] != left[i] || twinRight[i] != right[i]) {
                        throw new AssertionError("restored twin diverged at step " + step + " sample " + i);
                    }
                }
            }
            PsgChip.Snapshot snapshot = chip.captureSnapshot();
            update(crc, snapshot.lfsr());
            for (int c : snapshot.counters()) {
                update(crc, c);
            }
            for (boolean p : snapshot.polarities()) {
                update(crc, p ? 1 : 0);
            }
        }
        return crc.getValue();
    }

    private static int nextWrite(Random random) {
        int kind = random.nextInt(10);
        int ch = random.nextInt(3);
        return switch (kind) {
            // Tone latch + data: bias toward degenerate and tiny periods.
            case 0, 1 -> {
                int period = switch (random.nextInt(5)) {
                    case 0 -> 0;
                    case 1 -> 1;
                    case 2 -> 2 + random.nextInt(6);
                    case 3 -> 0x3FF;
                    default -> random.nextInt(0x400);
                };
                // Emitted as two bytes in sequence by the caller loop: latch now,
                // data next time; a lone data byte also exercises the latch.
                yield 0x80 | (ch << 5) | (period & 0xF);
            }
            case 2 -> random.nextInt(0x40);
            case 3, 4 -> 0x90 | (random.nextInt(4) << 5) | random.nextInt(16);
            case 5 -> 0x90 | (random.nextInt(4) << 5) | (random.nextBoolean() ? 0 : 0xF);
            case 6, 7 -> 0xE0 | random.nextInt(8);
            case 8 -> 0xC0 | random.nextInt(16);
            default -> random.nextBoolean() ? 0x00 : 0x3F;
        };
    }

    private static void update(CRC32 crc, int value) {
        crc.update(value);
        crc.update(value >>> 8);
        crc.update(value >>> 16);
        crc.update(value >>> 24);
    }
}
