package com.openggf.audio.synth;

import com.openggf.audio.synth.fast.FastYm2612Dsp;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TestYm2612ChunkedResampling {
    private static final int[] CALL_SIZES = {0, 1, 3, 735, 2, 734, 4096, 5000};

    @ParameterizedTest
    @ValueSource(doubles = {44100.0, 96000.0, 8000.0})
    void fastCoreMatchesSingleSampleRendering(double outputRate) {
        checkCalls(new FastYm2612Chip(new FastYm2612Dsp()), new FastYm2612Chip(new FastYm2612Dsp()), outputRate);
    }

    @ParameterizedTest
    @ValueSource(doubles = {44100.0, 96000.0, 8000.0})
    void accurateCoreAndNativeOutputMatchSingleSampleRendering(double outputRate) {
        Ym2612Chip chunked = new Ym2612Chip();
        Ym2612Chip scalar = new Ym2612Chip();
        var config = NativeCompatiblePcmOutput.Config.withFilter(NativeCompatiblePcmOutput.Filter.LOW_PASS);
        chunked.enableNativeCompatibleOutput(config);
        scalar.enableNativeCompatibleOutput(config);
        checkCalls(chunked, scalar, outputRate);
    }

    private static void checkCalls(FmChip chunked, FmChip scalar, double outputRate) {
        for (FmChip chip : new FmChip[] {chunked, scalar}) {
            chip.setOutputSampleRate(outputRate);
            chip.write(1, 0xb6, 0xc0);
            chip.write(0, 0x2b, 0x80);
        }
        compareCall(chunked, scalar, 735);
        FmChip.Snapshot checkpoint = chunked.captureSnapshot();
        for (int frames : CALL_SIZES) {
            compareCall(chunked, scalar, frames);
        }

        chunked.restoreSnapshot(checkpoint);
        scalar.restoreSnapshot(checkpoint);
        compareCall(chunked, scalar, 735);
        for (int frames : CALL_SIZES) {
            compareCall(chunked, scalar, frames);
        }
    }

    private static void compareCall(FmChip chunked, FmChip scalar, int frames) {
        int dacValue = 0xc0 + (frames % 31);
        chunked.write(0, 0x2a, dacValue);
        scalar.write(0, 0x2a, dacValue);

        int[] left = new int[frames + 1];
        int[] right = new int[frames + 1];
        Arrays.fill(left, 7);
        Arrays.fill(right, -11);
        int[] expectedLeft = left.clone();
        int[] expectedRight = right.clone();

        chunked.renderStereo(left, right, frames);
        int[] sampleLeft = new int[1];
        int[] sampleRight = new int[1];
        for (int i = 0; i < frames; i++) {
            sampleLeft[0] = expectedLeft[i];
            sampleRight[0] = expectedRight[i];
            scalar.renderStereo(sampleLeft, sampleRight, 1);
            expectedLeft[i] = sampleLeft[0];
            expectedRight[i] = sampleRight[0];
        }

        String context = frames + " frames at " + chunked.getOutputSampleRate() + " Hz";
        assertArrayEquals(expectedLeft, left, context + " left");
        assertArrayEquals(expectedRight, right, context + " right");
        FmChip.Snapshot expected = scalar.captureSnapshot();
        FmChip.Snapshot actual = chunked.captureSnapshot();
        if (expected instanceof FastYm2612Chip.Snapshot fast) {
            var actualFast = (FastYm2612Chip.Snapshot) actual;
            assertEquals(fast.internalCycles(), actualFast.internalCycles(), context + " internal cycles");
            assertEquals(fast.flushedOps(), actualFast.flushedOps(), context + " flushed ops");
            assertResamplerState(fast.resampler(), actualFast.resampler(), context);
        } else {
            var accurate = (Ym2612Chip.Snapshot) expected;
            var actualAccurate = (Ym2612Chip.Snapshot) actual;
            assertResamplerState(accurate.resampler(), actualAccurate.resampler(), context);
        }
        assertEquals(expected, actual, context + " chip state");
    }

    private static void assertResamplerState(BlipResampler.Snapshot expected, BlipResampler.Snapshot actual,
                                            String context) {
        assertEquals(expected.inputIndex(), actual.inputIndex(), context + " input index");
        assertEquals(expected.outputPos(), actual.outputPos(), context + " output position");
        assertEquals(expected.head(), actual.head(), context + " ring head");
    }
}
