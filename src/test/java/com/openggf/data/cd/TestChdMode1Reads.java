package com.openggf.data.cd;

import com.openggf.data.cd.chd.ChdFormatException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TestChdMode1Reads {
    private static final int HUNK = SyntheticChd.HUNK_FRAMES * 2048;

    @Test
    void aStageReadRechecksCorruptDataOnceAndDoesNotCacheIt(@TempDir Path dir) throws IOException {
        Path file = SyntheticChd.write(dir.resolve("corrupt.chd"), new byte[3 * HUNK]);
        byte[] image = Files.readAllBytes(file);
        image[SyntheticChd.firstHunkOffset(image)] ^= 1;
        Files.write(file, image);
        try (var disc = ChdDiscImage.open(file)) {
            var failure = assertThrows(ChdFormatException.class, () -> disc.readMode1Bytes(1, 0, 3 * HUNK));
            assertEquals(1, failure.getSuppressed().length, "batch failure retained on the serial recheck");
            assertEquals(failure.getMessage(), failure.getSuppressed()[0].getMessage());
            assertThrows(ChdFormatException.class, () -> disc.readMode1Bytes(1, 0, 1));
            assertArrayEquals(new byte[32], disc.readMode1Bytes(1, HUNK, 32));
        }
    }

    @Test
    void partialSectorsAcrossBatchesIncludeCachedAndFreshHunks(@TempDir Path dir) throws IOException {
        byte[] data = new byte[67 * HUNK];
        new Random(12).nextBytes(data);
        try (var disc = ChdDiscImage.open(SyntheticChd.write(dir.resolve("stage.chd"), data))) {
            assertArrayEquals(Arrays.copyOfRange(data, HUNK, HUNK + 7), disc.readMode1Bytes(1, HUNK, 7));
            int start = HUNK - 19;
            int end = data.length - 31;
            assertArrayEquals(Arrays.copyOfRange(data, start, end), disc.readMode1Bytes(1, start, end - start));
            assertArrayEquals(Arrays.copyOfRange(data, end, data.length), disc.readMode1Bytes(1, end, 31));
            assertArrayEquals(new byte[0], disc.readMode1Bytes(1, data.length, 0));
        }
    }

    @Test
    void rawSectorsDropHeadersAndTrailersEvenAtUnalignedEnds() throws IOException {
        try (var disc = ChdDiscImage.open(Path.of("src/test/resources/cd/chd/mixed-cdlz.chd"))) {
            byte[] actual = disc.readMode1Bytes(1, 2045, 20 * 2048);
            byte[] expected = new byte[21 * 2048];
            for (int i = 0; i < 21; i++) {
                System.arraycopy(disc.readRawFrames(1, i, 1), 16, expected, i * 2048, 2048);
            }
            assertArrayEquals(Arrays.copyOfRange(expected, 2045, 2045 + actual.length), actual);
            // Frame 21 in the mixed fixture has a damaged sync pattern. Check only requested sectors.
            assertThrows(IOException.class, () -> disc.readMode1Bytes(1, 2045, actual.length + 4));
        }
    }

    @Test
    void rawAudioStillFillsTheRequestedWindowInFrameOrder() throws IOException {
        try (var disc = ChdDiscImage.open(Path.of("src/test/resources/cd/chd/mixed-cdlz.chd"))) {
            int frames = 20;
            int bytes = DiscTrack.Mode.AUDIO.frameBytes();
            byte[] expected = new byte[frames * bytes + 12];
            for (int i = 0; i < frames; i++) {
                System.arraycopy(disc.readAudioFrames(4, i, 1), 0, expected, 5 + i * bytes, bytes);
            }
            byte[] actual = new byte[expected.length];
            disc.readRawFramesInto(4, 0, frames, actual, 5);
            assertArrayEquals(expected, actual);
        }
    }
}
