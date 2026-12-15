package com.openggf.audio.synth;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestPsgChipLevelEmission {

    @Test
    void randomizedRegisterScriptMatchesSingleSampleRendersAndLegacyPcm() throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (PsgChip.ChipType type : PsgChip.ChipType.values()) {
            for (double rate : new double[] {PsgChip.TICK_RATE_HZ, 44100, 48000}) {
                compareRenderSizes(digest, type, rate);
            }
        }
        // Stereo PCM from the per-tick level scan at 3f42f5a5b2.
        assertEquals("42a906ae570c8acaf8c59b98274eff185bc61631d6b5e30f66123ff8b10b2a32",
                HexFormat.of().formatHex(digest.digest()));
    }

    @Test
    void writesAtTheNextBoundaryCanSupersedePendingToneAndNoiseEdges() {
        PsgChip chip = new PsgChip(PsgChip.TICK_RATE_HZ, PsgChip.ChipType.DISCRETE);
        chip.write(0xC1); // Tone 2 period 1 also clocks the periodic noise.
        chip.write(0xD0);
        chip.write(0xE3);
        chip.write(0xF0);
        chip.renderStereo(new int[29], new int[29]);

        // The final tick raises tone 2 and shifts the first 1 into the noise output.
        PsgChip.Snapshot boundary = chip.captureSnapshot();
        assertTrue(boundary.polarities()[2]);
        assertEquals(1, boundary.lfsr() & 1);
        assertArrayEquals(new int[4], boundary.emittedLeft());
        assertArrayEquals(new int[4], boundary.emittedRight());

        chip.renderStereo(new int[1], new int[1]);
        assertArrayEquals(new int[] {0, 0, PsgChip.FULL_SCALE, PsgChip.FULL_SCALE},
                chip.captureSnapshot().emittedLeft());

        chip.restoreSnapshot(boundary);
        chip.setMute(2, true);
        chip.write(0xE3); // Reset the LFSR before the pending level can be emitted.
        chip.renderStereo(new int[1], new int[1]);
        assertArrayEquals(new int[4], chip.captureSnapshot().emittedLeft());
        assertArrayEquals(new int[4], chip.captureSnapshot().emittedRight());
    }

    private static void compareRenderSizes(MessageDigest digest, PsgChip.ChipType type, double rate) {
        PsgChip chunked = new PsgChip(rate, type);
        PsgChip sliced = new PsgChip(rate, type);
        Random random = new Random(0x76489L);
        int[] edgePeriods = {0, 1, 2, 1023};
        int[] oneLeft = new int[1];
        int[] oneRight = new int[1];
        for (int block = 0; block < 96; block++) {
            int noise = (block / 4) & 7;
            int panning = block % 13 == 0 ? 0 : random.nextInt(1, 256);
            int preamp = random.nextInt(25, 201);
            for (PsgChip chip : new PsgChip[] {chunked, sliced}) {
                chip.write(0xE0 | noise);
                chip.configure(preamp, panning);
            }
            for (int ch = 0; ch < 4; ch++) {
                int period = ch == 2 ? edgePeriods[block % 4] : random.nextInt(1024);
                int attenuation = random.nextInt(16);
                int gain = random.nextInt(1025);
                boolean muted = random.nextInt(5) == 0;
                for (PsgChip chip : new PsgChip[] {chunked, sliced}) {
                    if (ch < 3) {
                        chip.write(0x80 | (ch << 5) | (period & 0xF));
                        chip.write(period >>> 4);
                    }
                    chip.write(0x90 | (ch << 5) | attenuation);
                    chip.setOutputGain(ch, gain);
                    chip.setMute(ch, muted);
                }
            }

            int len = switch (block % 3) {
                case 0 -> 1;
                case 1 -> random.nextInt(2, 32);
                default -> random.nextInt(256, 1025);
            };
            int[] actualLeft = new int[len];
            int[] actualRight = new int[len];
            int[] expectedLeft = new int[len];
            int[] expectedRight = new int[len];
            chunked.renderStereo(actualLeft, actualRight);
            ByteBuffer pcm = ByteBuffer.allocate(len * 2 * Integer.BYTES);
            for (int i = 0; i < len; i++) {
                oneLeft[0] = 0;
                oneRight[0] = 0;
                sliced.renderStereo(oneLeft, oneRight);
                expectedLeft[i] = oneLeft[0];
                expectedRight[i] = oneRight[0];
                pcm.putInt(oneLeft[0]).putInt(oneRight[0]);
            }
            String result = type + " at " + rate + " Hz, block " + block;
            assertArrayEquals(expectedLeft, actualLeft, "left: " + result);
            assertArrayEquals(expectedRight, actualRight, "right: " + result);
            digest.update(pcm.array());
        }
    }
}
