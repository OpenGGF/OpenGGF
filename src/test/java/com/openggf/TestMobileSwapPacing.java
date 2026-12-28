package com.openggf;

import com.openggf.configuration.DisplayPacing;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Real live scheduler with a compositor that can hold the producer until refresh. */
class TestMobileSwapPacing implements LiveFrameRuntime.Owner {
    private static final long SECOND = 1_000_000_000L, REFRESH = 16_666_667;
    private long now, draw = 11_700_000;
    private int interval, ticks, polls, swaps;
    private boolean supported = true, mobile = true, automatic = true, blocking = true, clamped, stallInDraw;
    private boolean capture, reverse, protectedInput, paused, screenshot, interpolate;
    private DisplayOutput output = new DisplayOutput(1, 60);
    private final List<Integer> intervals = new ArrayList<>();
    private final LiveFrameRuntime runtime = new LiveFrameRuntime(this, () -> now);

    public LiveFrameRuntime.HostState hostState() {
        return new LiveFrameRuntime.HostState(60, 60, true, paused, this, capture, false,
                DisplayPacing.AUTO, output, true, interpolate, screenshot, automatic);
    }
    public int automaticBatchLimit() {
        return protectedInput ? 1 : mobile ? LiveFrameRuntime.MOBILE_BATCH : LiveFrameRuntime.MAX_TICKS_PER_BATCH;
    }
    public boolean supportsAsyncSwap() { return supported; }
    public boolean requiresOwnPicture() { return reverse; }
    public boolean tick(boolean active) { now += 6_400_000; ticks++; return true; }
    public boolean draw(LivePictureRequest picture) {
        now += draw;
        if (stallInDraw && interval == 0) now += 8_000_000;
        return true;
    }
    public void swapInterval(int next) { intervals.add(next); interval = next; }
    public void swap() {
        swaps++;
        now += 1_400_000;
        if (blocking && (interval != 0 || clamped)) now = (now / REFRESH + 1) * REFRESH;
    }
    public void serviceDevice() { polls++; }

    private void runSeconds(int seconds) {
        long end = now + seconds * SECOND;
        while (now < end) {
            var step = runtime.iterate();
            assertTrue(step.services() <= automaticBatchLimit());
            now = Math.max(now, step.wakeAtNanos());
        }
    }

    @Test void releasesRepeatedWaitsAndKeepsTheServiceClock() {
        runSeconds(6);
        assertEquals(List.of(1, 0), intervals);
        assertTrue(swaps > 240);
        assertEquals(360, ticks, 4);
        assertTrue(polls >= swaps);
        assertEquals(0, runtime.statistics().discardedWallNanos());
        draw = 2_000_000;
        runSeconds(4);
        assertEquals(List.of(1, 0, 1), intervals);
        assertEquals(600, ticks, 4);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ineffectiveTrialFallsBackOnce(boolean movesIntoDraw) {
        clamped = !movesIntoDraw;
        stallInDraw = movesIntoDraw;
        runSeconds(8);
        assertEquals(List.of(1, 0, 1), intervals);
    }

    @ParameterizedTest
    @ValueSource(strings = {"healthy", "immediate", "unsupported", "desktop", "manual", "interpolated", "fasterPanel"})
    void leavesOtherPresentationModesAlone(String mode) {
        switch (mode) {
            case "healthy" -> draw = 2_000_000;
            case "immediate" -> blocking = false;
            case "unsupported" -> supported = false;
            case "desktop" -> mobile = false;
            case "manual" -> automatic = false;
            case "interpolated" -> interpolate = true;
            case "fasterPanel" -> output = new DisplayOutput(1, 90);
        }
        runSeconds(5);
        assertEquals(List.of(1), intervals);
    }

    @ParameterizedTest
    @ValueSource(strings = {"capture", "reverse", "protected", "paused", "screenshot", "output", "suspend"})
    void restoresPacingBeforeNextProtectedSwap(String transition) {
        runSeconds(3);
        assertEquals(0, interval);
        switch (transition) {
            case "capture" -> capture = true;
            case "reverse" -> reverse = true;
            case "protected" -> protectedInput = true;
            case "paused" -> paused = true;
            case "screenshot" -> screenshot = true;
            case "output" -> output = new DisplayOutput(2, 60);
            case "suspend" -> runtime.suspendOutput();
        }
        runtime.iterate();
        assertEquals(List.of(1, 0, 1), intervals);
    }
}
