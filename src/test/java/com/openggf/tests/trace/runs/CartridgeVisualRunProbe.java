package com.openggf.tests.trace.runs;

import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.tests.trace.TraceReplayRomCatalogueExtension;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Manual whole-movie check of the production cartridge launcher and game loop.
 * Inputs are the installed V5 run directories, their BK2 files and the usual
 * cartridge images. December 2026 trace audit. Select with -Dtest=CartridgeVisualRunProbe.
 */
@ExtendWith(TraceReplayRomCatalogueExtension.class)
class CartridgeVisualRunProbe {
    @AfterEach
    void tearDown() {
        VisualRunReplayHarness.tearDown();
    }

    @RequiresRom(SonicGame.SONIC_1)
    @ParameterizedTest
    @ValueSource(strings = {"s1/runs/s1-ghz-maze-roundtrip", "s1/runs/s1-sonic-complete-withemeralds"})
    void sonic1(String run) throws Exception {
        replay(run);
    }

    @RequiresRom(SonicGame.SONIC_2)
    @ParameterizedTest
    @ValueSource(strings = {"s2/runs/s2-ehz-halfpipe-roundtrip", "s2/runs/s2-sonic-tails-complete-emeralds",
            "kis2/runs/kis2-full-run-all-emeralds"})
    void sonic2(String run) throws Exception {
        replay(run);
    }

    @RequiresRom(SonicGame.SONIC_3K)
    @ParameterizedTest
    @ValueSource(strings = {"s3k/runs/s3-knux-multibonus-ss", "s3k/runs/s3k-knuckles-complete-superemeralds",
            "s3k/runs/s3k-sonic-tails-complete-emeralds", "s3k/runs/s3k-tails-full-chain-all-emeralds"})
    void sonic3k(String run) throws Exception {
        replay(run);
    }

    private static void replay(String run) throws Exception {
        var directory = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces", run));
        var segments = TraceRunManifest.load(directory.resolve("run_manifest.json")).segments();
        var last = segments.getLast();
        int end = Math.addExact(last.bk2FrameOffset(), last.traceFrameCount());
        var result = VisualRunReplayHarness.replay(directory, Math.multiplyExact(end, 2));
        System.out.printf("Visual replay %s %s segment=%d steps=%d cursor=%d lastEnd=%d%n",
                run, result.outcome(), result.currentSegmentIndex(), result.steps(), result.sharedCursor(), end);
        assertEquals(VisualRunReplayHarness.Outcome.COMPLETED, result.outcome(), result::toString);
        assertEquals(segments.size() - 1, result.currentSegmentIndex(), result::toString);
        assertTrue(result.sharedCursor() >= end, result::toString);
    }
}
