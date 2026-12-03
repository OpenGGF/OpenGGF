package com.openggf.trace.replay;

import com.openggf.debug.playback.Bk2Movie;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.TraceMetadata;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestTraceReplaySessionBootstrapClockParity {
    private static final Path RUN = Path.of(
            "src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds");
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
    void completedInputRowCanWrapTheLowWord() {
        assertEquals(0x10000, TraceReplaySessionBootstrap.reconstructRowZeroVblankCounter(0, 0xFFFF));
        assertEquals(0xFFFF, TraceReplaySessionBootstrap.reconstructRowZeroVblankCounter(0xFFFF, 0x10000));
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
