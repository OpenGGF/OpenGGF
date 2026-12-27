package com.openggf.game.sonic2.scroll;

import com.openggf.game.GameServices;
import com.openggf.game.session.EngineTiming;
import com.openggf.game.timing.VIntRunCounter;
import com.openggf.level.scroll.BgTilemapUpdateMode;
import com.openggf.level.scroll.ScrollProjection;
import com.openggf.level.scroll.ScrollProjectionContext;
import com.openggf.level.scroll.ScrollView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestScrollClock {
    @Test
    void oilHazeUsesInterruptCountOnlyForLiveUpdates() {
        try (var game = mockStatic(GameServices.class);
             var timing = mockStatic(EngineTiming.class)) {
            game.when(GameServices::hasRuntime).thenReturn(true);
            timing.when(EngineTiming::vIntRunCounter).thenReturn(new VIntRunCounter(8));
            var live = new SwScrlOoz(null);
            var entry = new SwScrlOoz(null, true);
            live.update(new int[224], 0, 0, 3, 0);
            entry.update(new int[224], 0, 0, 3, 0);
            assertEquals(-1, live.getHeatHazePhaseCounter());
            assertEquals(0, entry.getHeatHazePhaseCounter());
        }
    }

    @Test
    void casinoRippleKeepsTheInterruptPhaseOfTheCapturedPicture() {
        var tables = mock(ParallaxTables.class);
        when(tables.getRippleSigned(31)).thenReturn(5);
        var lines = new int[224];
        var nativeView = new ScrollProjection(lines, null, null, null, (short) 0, (short) 0,
                0, 512, 0, 0, BgTilemapUpdateMode.STATIC_WINDOW);
        var context = new ScrollProjectionContext(0, 0, 3, 0, 320, 224, nativeView);
        var casino = new SwScrlCnz(tables);
        try (var game = mockStatic(GameServices.class);
             var timing = mockStatic(EngineTiming.class)) {
            game.when(GameServices::hasRuntime).thenReturn(true);
            timing.when(EngineTiming::vIntRunCounter).thenReturn(new VIntRunCounter(8), new VIntRunCounter(16));
            casino.update(lines, 0, 0, 3, 0);
            assertEquals(5, (short) lines[128]);
            var phase = casino.captureProjection(context);
            casino.update(new int[224], 0, 0, 4, 0);
            assertArrayEquals(lines, phase.sample(new ScrollView(0, 0, 320, 224)).horizontal());
        }
    }
}
