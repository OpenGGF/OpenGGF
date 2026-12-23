package com.openggf.game.soniccd.media;

import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdTestMedia;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The media check's progress listener hears the whole check and changes nothing it decides. */
class TestCdMediaCheckProgress {
    @TempDir Path dir;

    private static final class Recorder implements MediaCheckProgress {
        final List<Double> fractions = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        @Override public void checked(double fraction) {
            fractions.add(fraction);
            times.add(System.nanoTime());
        }
    }

    @Test
    void progressRisesFromZeroToExactlyOneAndLeavesTheIdentityUnchanged() throws Exception {
        Path disc = SyntheticProgramDisc.write(dir.resolve("usa"), CdReleaseVariant.USA);
        Recorder recorder = new Recorder();
        CdObservedMediaIdentity heard;
        try (var assets = CdProgramAssets.open(disc, Optional.empty(), Optional.empty(), recorder)) {
            heard = assets.identity();
            int calls = recorder.fractions.size();
            assets.audioTrackFrames(2);
            assertEquals(calls, recorder.fractions.size(), "no progress after the open returned");
        }
        CdObservedMediaIdentity plain;
        try (var assets = CdProgramAssets.open(disc)) {
            plain = assets.identity();
        }
        assertEquals(plain, heard);
        assertMonotonicToOne(recorder.fractions);
    }

    @Test
    void aRefusedDiscGivesTheSameRefusalWithAListener() throws Exception {
        Path other = SyntheticProgramDisc.write(dir.resolve("japan"), CdReleaseVariant.JAPAN);
        IOException plain = assertThrows(IOException.class, () -> CdHostedMedia.openVerified(other));
        Recorder recorder = new Recorder();
        IOException heard = assertThrows(IOException.class, () -> CdHostedMedia.openVerified(other, recorder));
        assertEquals(plain.getMessage(), heard.getMessage());
        assertMonotonic(recorder.fractions);
    }

    @Test
    void anIncompleteDiscFailsTheSameWayWithAListener() throws Exception {
        Path disc = SyntheticProgramDisc.write(dir.resolve("broken"), CdReleaseVariant.USA);
        Files.delete(disc.resolveSibling("audio12.bin"));
        IOException plain = assertThrows(IOException.class, () -> CdProgramAssets.open(disc));
        Recorder recorder = new Recorder();
        IOException heard = assertThrows(IOException.class,
                () -> CdProgramAssets.open(disc, Optional.empty(), Optional.empty(), recorder));
        assertEquals(plain.getMessage(), heard.getMessage());
        assertTrue(recorder.fractions.isEmpty() || recorder.fractions.getLast() < 1.0, "a failed check never reports done");
    }

    /** The real disc: progress runs from 0 to exactly 1 in order; the pace against elapsed time is printed. */
    @Test
    void theUsaDiscReportsItsWholeCheck() throws Exception {
        Optional<Path> disc = CdTestMedia.optionalUsaDisc();
        assumeTrue(disc.isPresent(), "no Sonic CD disc configured");
        Recorder recorder = new Recorder();
        long start = System.nanoTime();
        try (var source = CdHostedMedia.openVerified(disc.get(), recorder)) {
            assertTrue(source.identity().startsWith("disc:scd:"));
        }
        assertMonotonicToOne(recorder.fractions);
        long end = recorder.times.getLast();
        double worst = 0;
        for (int i = 0; i < recorder.fractions.size(); i++) {
            double elapsed = (recorder.times.get(i) - start) / (double) (end - start);
            worst = Math.max(worst, Math.abs(elapsed - recorder.fractions.get(i)));
            if (i % Math.max(1, recorder.fractions.size() / 20) == 0) {
                System.out.printf("progress %.3f at %.3f of the check%n", recorder.fractions.get(i), elapsed);
            }
        }
        // Printed, not asserted: wall-clock pacing depends on the machine's load.
        System.out.printf("worst meter lag %.3f over %d ms%n", worst, (end - start) / 1_000_000);
    }

    private static void assertMonotonicToOne(List<Double> fractions) {
        assertTrue(fractions.size() > 2, "progress reported " + fractions.size() + " times");
        assertEquals(0.0, fractions.getFirst());
        assertEquals(1.0, fractions.getLast());
        assertEquals(1, fractions.stream().filter(f -> f == 1.0).count(), "only the finished check reports 1");
        assertMonotonic(fractions);
    }

    private static void assertMonotonic(List<Double> fractions) {
        for (int i = 1; i < fractions.size(); i++) {
            assertTrue(fractions.get(i) >= fractions.get(i - 1), "progress fell at " + i);
            assertTrue(fractions.get(i) >= 0 && fractions.get(i) <= 1);
        }
    }
}
