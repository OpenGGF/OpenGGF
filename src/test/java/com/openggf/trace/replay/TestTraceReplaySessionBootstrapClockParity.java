package com.openggf.trace.replay;

import com.openggf.camera.CameraSubpixelAccess;
import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceReplayBootstrap;
import com.openggf.trace.catalog.TraceCatalog;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestTraceReplaySessionBootstrapClockParity {
    private static final Path RUN = Path.of(
            "src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds");
    private static final Path SLICES = Path.of("src/test/resources/traces/s3k");
    private static Bk2Movie movie;

    @BeforeAll
    static void readMovie() throws Exception {
        var entry = RUN.resolve("hpz_3");
        Path moviePath = TraceCatalog.resolveRunSegmentBk2(entry, TraceMetadata.load(entry.resolve("metadata.json")));
        assertNotNull(moviePath);
        movie = new Bk2MovieLoader().load(moviePath);
    }

    @ParameterizedTest
    @CsvSource({"hpz_3, 465044, 0x11E1, 0x000711E0", "mhz_6, 263465, 0xFFF5, 0x0003FFF4"})
    void standaloneClockMatchesNativeObservation(
            String segment, int offset, int lowWord, int expectedBeforeRowZero) throws Exception {
        var trace = TraceData.load(RUN.resolve(segment));
        assertEquals(offset, trace.metadata().bk2FrameOffset());
        assertEquals(lowWord, trace.initialVblankCounter());
        assertEquals(expectedBeforeRowZero, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace, movie));
        assertEquals(lowWord - 1, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace));
        if (segment.equals("mhz_6")) {
            assertEquals(0x000400AE, expectedBeforeRowZero + 1 + 185);
        }
    }

    @Test
    void recordedLoadKeepsTheFreshLevelClockButAnOrdinaryStartSeedsThePreviousFrame() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        try {
            var metadata = TraceFixtures.metadata("s3k", 0, 1);
            var preLevel = TraceFixtures.frameWithCounters(0, 150);
            var firstStep = TraceFixtures.frameWithCounters(1, 151);
            var recordedLoad = TraceFixtures.trace(metadata, List.of(preLevel, firstStep),
                    Map.of(0, List.of(new TraceEvent.ZoneActState(0, null, null, null, 4)),
                           1, List.of(new TraceEvent.ZoneActState(1, null, null, null, 12))));
            var level = GameServices.level();
            level.setFrameCounter(0);
            var start = TraceReplayBootstrap.ReplayStartState.DEFAULT;
            TraceReplaySessionBootstrap.alignFrameCountersForReplayStart(recordedLoad, start, null, preLevel);
            level.advanceLevelFrameCounter();
            assertEquals(1, level.getFrameCounter(), "first object pass after the recorded load");

            var inLevel = TraceFixtures.frameWithCounters(37, 150);
            var cold = TraceFixtures.trace(metadata, List.of(inLevel));
            TraceReplaySessionBootstrap.alignFrameCountersForReplayStart(cold, start, null, inLevel);
            level.advanceLevelFrameCounter();
            assertEquals(37, level.getFrameCounter(), "a recording that starts in gameplay");
        } finally {
            TestEnvironment.resetAll();
        }
    }

    @Test
    void onlyAColdStartCanSupplyTheMissingCameraFraction() throws Exception {
        TestEnvironment.resetAll();
        var camera = GameServices.camera();
        var metadata = TraceMetadata.load(RUN.resolve("ddz/metadata.json"));
        assertEquals(0x6E0FD9C0, metadata.levelEntryRam().get("camera_x_pos"));
        var trace = TraceFixtures.trace(metadata, List.of(TraceFixtures.frameWithCounters(1, 1)));
        var fixture = mock(TraceReplayFixture.class);
        camera.setX((short) 0x1234);
        CameraSubpixelAccess.setXFraction(camera, 0x0400);
        try {
            TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture, true);
            assertEquals(0x12340400, CameraSubpixelAccess.xFixed(camera),
                    "a running camera already owns its low word");
            var withLoad = TraceFixtures.trace(metadata,
                    List.of(TraceFixtures.frameWithCounters(0, 1), TraceFixtures.frameWithCounters(1, 2)),
                    Map.of(0, List.of(new TraceEvent.ZoneActState(0, null, null, null, 4)),
                           1, List.of(new TraceEvent.ZoneActState(1, null, null, null, 12))));
            assertTrue(TraceReplayBootstrap.hasRecordedPreLevelPrefix(withLoad));
            TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(withLoad, fixture);
            assertEquals(0x12340400, CameraSubpixelAccess.xFixed(camera),
                    "the recorded load already supplied the camera");
            TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap(trace, fixture);
            assertEquals(0x1234DDC0, CameraSubpixelAccess.xFixed(camera),
                    "a cold load retains its integer position and adds its own scroll to the entry fraction");
        } finally {
            TestEnvironment.resetAll();
        }
    }

    @Test
    void completedInputRowCanWrapTheLowWord() {
        assertEquals(0x10000, TraceReplaySessionBootstrap.reconstructRowZeroVblankCounter(0, 0xFFFF));
        assertEquals(0xFFFF, TraceReplaySessionBootstrap.reconstructRowZeroVblankCounter(0xFFFF, 0x10000));
    }

    @Test
    void standaloneSliceUsesItsDeclaredPowerOnMovie() throws Exception {
        var trace = TraceData.load(SLICES.resolve("mhz_completerun"));
        var sliceMovie = new Bk2MovieLoader().load(
                SLICES.resolve("_movies").resolve("s3k-complete-sonic-tails.bk2"));

        assertEquals(209756, trace.metadata().bk2FrameOffset());
        assertEquals(0x3329, trace.initialVblankCounter());
        int beforeRowZero = TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace, sliceMovie);
        assertEquals(0x00033328, beforeRowZero);
        assertEquals(0x00035CAF, beforeRowZero + 1 + 10630);
        assertEquals(0x3328, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace));
        assertEquals(0x3328, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace, movie));
    }

    @ParameterizedTest
    @CsvSource({
            "original.bk2, wrong, false",
            "original.bk2, '', false",
            "missing.bk2, cartridge, false",
            "'', cartridge, false",
            "original.bk2, cartridge, true"
    })
    void sliceMustCorroborateItsDeclaredRecording(
            String source, String checksum, boolean invalidManifest, @TempDir Path dir) throws Exception {
        Path slice = Files.createDirectory(dir.resolve("slice"));
        if (invalidManifest) {
            Files.writeString(dir.resolve("run_manifest.json"), "{}");
        }
        Path original = Files.createFile(slice.resolve("original.bk2"));
        Path metadata = slice.resolve("metadata.json");
        Files.writeString(metadata, """
                {"trace_schema":5,"game":"s3k","zone":"mhz","zone_id":7,"act":1,
                 "bk2_frame_offset":209756,"source_bk2":"%s","rom_checksum":"%s"}
                """.formatted(source, checksum));
        var trace = mock(TraceData.class);
        when(trace.metadata()).thenReturn(TraceMetadata.load(metadata));
        when(trace.sourceDirectory()).thenReturn(Optional.of(slice));
        when(trace.frameCount()).thenReturn(1);
        when(trace.getFrame(0)).thenReturn(TraceFixtures.frameWithCounters(0, 0x3329));
        when(trace.initialVblankCounter()).thenReturn(0x3329);
        var attached = mock(Bk2Movie.class);
        when(attached.getSourcePath()).thenReturn(original);
        when(attached.getFrameCount()).thenReturn(209757);
        when(attached.getHeaderMetadata()).thenReturn(Map.of("Platform", "GEN", "SHA1", "cartridge"));

        assertEquals(0x3328, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace, attached));
    }

    @Test
    void refusesAnObservationThatCannotFitBeforeTheEndOfRowZero() {
        assertThrows(IllegalStateException.class,
                () -> TraceReplaySessionBootstrap.reconstructRowZeroVblankCounter(6, 4));
    }

    @Test
    void missingOffsetKeepsLegacyCounter(@TempDir Path dir) throws Exception {
        var path = dir.resolve("metadata.json");
        Files.writeString(path, """
                {"trace_schema":5,"game":"s3k","zone":"hpz","zone_id":10,"act":1}
                """);
        var trace = TraceFixtures.trace(TraceMetadata.load(path),
                List.of(TraceFixtures.frameWithCounters(0, 0xCAFE)));
        assertEquals(0xCAFD, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace, movie));
    }

    @Test
    void savestateMovieKeepsLegacyCounter() throws Exception {
        var trace = TraceData.load(RUN.resolve("hpz_3"));
        Bk2Movie savestate = mock(Bk2Movie.class);
        when(savestate.getSourcePath()).thenReturn(movie.getSourcePath());
        when(savestate.getFrameCount()).thenReturn(movie.getFrameCount());
        when(savestate.getHeaderMetadata()).thenReturn(Map.of("Platform", "GEN", "StartsFromSavestate", "True"));
        assertEquals(0x11E0, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace, savestate));
    }

    @Test
    void legacyPreRowArithmeticPreservesZeroAndFullCounter() {
        TraceData trace = mock(TraceData.class);
        when(trace.initialVblankCounter()).thenReturn(0, 0xFFFF, 0x711E1);
        assertEquals(-1, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace));
        assertEquals(0xFFFE, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace));
        assertEquals(0x711E0, TraceReplaySessionBootstrap.vblankCounterBeforeRowZero(trace));
    }
}
