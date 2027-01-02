package com.openggf;

import com.openggf.configuration.DisplayPacing;
import com.openggf.level.PictureSelection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Live host deadlines on a monotonic test clock, including optional interpolation,
 * automatic recovery and the controls that retain individual service pictures.
 */
class TestLiveFrameLoadShedding {
    private static final long SECOND = 1_000_000_000L;
    private static final long MS = 1_000_000L;
    private long now;

    /** Region services, picture work and the costs the host spends on each, in fake host time. */
    private final class LoadedHost implements LiveFrameRuntime.Owner {
        int hz = 60;
        int cap = 144;
        boolean automatic, interpolation = true;
        DisplayPacing pacing = DisplayPacing.EXACT;
        /** Advertised output; a blocking swap returns on the first vblank of {@code vblankPeriod} after the draw. */
        DisplayOutput output = new DisplayOutput(1, 240);
        long vblankPhase, vblankPeriod;
        boolean focused = true, paused;
        /** Tick cost from the service index; interpolation history adds {@code historyCost} when active. */
        IntUnaryOperator tickMs = tick -> 0;
        long historyCost, drawCost;
        boolean screenshot, capture, quarterSpeed, individual, anyMoment;
        int ticks;
        final List<Long> tickStarts = new ArrayList<>();
        final List<Boolean> retained = new ArrayList<>();
        final StringBuilder events = new StringBuilder();
        final List<LivePictureRequest> requests = new ArrayList<>();

        public LiveFrameRuntime.HostState hostState() {
            return new LiveFrameRuntime.HostState(hz, cap, focused, paused, "visit", capture, false,
                    pacing, output, true, interpolation, screenshot, automatic);
        }
        public boolean tick(boolean active) {
            tickStarts.add(now);
            retained.add(active);
            events.append('T');
            now += tickMs.applyAsInt(ticks++) * MS + (active ? historyCost : 0);
            return true;
        }
        public boolean requiresOwnPicture() { return individual; }
        public boolean showsAnyMoment() { return anyMoment; }
        public PictureSelection pacingPicture(double hostPhase) {
            return quarterSpeed ? PictureSelection.between((ticks % 4 + hostPhase) / 4) : null;
        }
        public boolean draw(LivePictureRequest picture) {
            requests.add(picture);
            events.append(picture.selection() instanceof PictureSelection.Between ? 'b' : 'p');
            screenshot = false;
            now += drawCost;
            return true;
        }
        public void swap() {
            if (vblankPeriod > 0) now = vblankPhase + (Math.floorDiv(now - vblankPhase, vblankPeriod) + 1) * vblankPeriod;
        }
        public void swapInterval(int interval) { assertEquals(1, interval); }
        public void serviceDevice() { }
    }

    /** Host-observable outcome of one timeline. */
    record Outcome(int services, int lostServices, int lateServices, int unorderedServices, int blended,
                   int optionalPictures, int delayedServices, long maxServiceDelayNanos) { }

    private Outcome run(LoadedHost host, long span) {
        now = 0;
        var runtime = new LiveFrameRuntime(host, () -> now);
        var last = runtime.iterate();
        while (last.wakeAtNanos() <= span) {
            now = Math.max(now, last.wakeAtNanos());
            last = runtime.iterate();
        }
        long period = SECOND / host.hz;
        int late = 0;
        for (int i = 1; i < host.tickStarts.size(); i++) {
            if (host.tickStarts.get(i) - host.tickStarts.get(i - 1) > period * 3 / 2) late++;
        }
        // Every completed service shows a picture before the next service starts.
        int unordered = 0;
        String events = host.events.toString();
        for (int i = 0; i + 1 < events.length(); i++) {
            if (events.charAt(i) == 'T' && events.charAt(i + 1) == 'T') unordered++;
        }
        int blended = (int) events.chars().filter(c -> c == 'b').count();
        // A picture that does not directly follow a service is optional.
        int optional = 0;
        for (int i = 1; i < events.length(); i++) {
            if (events.charAt(i) != 'T' && events.charAt(i - 1) != 'T') optional++;
        }
        // Delay of each service start past its due time on the unbroken region grid.
        long maxDelay = 0;
        int delayed = 0;
        for (int i = 0; i < host.tickStarts.size(); i++) {
            long due = host.tickStarts.getFirst() + Math.round(i * (double) SECOND / host.hz);
            long delay = host.tickStarts.get(i) - due;
            if (delay > MS / 10) delayed++;
            maxDelay = Math.max(maxDelay, delay);
        }
        var outcome = new Outcome(host.ticks, (int) (span / period) - host.ticks, late, unordered, blended,
                optional, delayed, maxDelay);
        System.out.println("load-shedding " + outcome + " " + runtime.statistics());
        return outcome;
    }

    private LoadedHost automaticHost(int hz) {
        var host = new LoadedHost();
        host.hz = host.cap = hz;
        host.automatic = true;
        host.pacing = DisplayPacing.AUTO;
        host.interpolation = false;
        host.output = DisplayOutput.UNKNOWN;
        return host;
    }

    @ParameterizedTest @CsvSource({"60,23", "60,48", "50,23", "50,48"})
    void automaticWindowKeepsRegionTimeWhenOnlyDrawingIsTooExpensive(int hz, int drawMs) {
        var host = automaticHost(hz);
        host.tickMs = tick -> 2;
        host.drawCost = drawMs * MS;
        var runtime = new LiveFrameRuntime(host, () -> now);
        var last = runtime.iterate();
        long start = now;
        while (now - start < 10 * SECOND) {
            now = Math.max(now, last.wakeAtNanos());
            last = runtime.iterate();
            assertTrue(last.services() <= LiveFrameRuntime.MAX_TICKS_PER_BATCH);
            assertTrue(last.presented(), "every batch ends in a new picture");
        }
        var stats = runtime.statistics();
        assertEquals(10 * hz, host.ticks, LiveFrameRuntime.MAX_TICKS_PER_BATCH);
        assertEquals(0, stats.pendingTicks());
        assertEquals(0, stats.discardedWallNanos());
        assertTrue(stats.pictures() < stats.services());
        assertEquals(hz, stats.pictureCap());
    }

    @Test void aFasterPanelCanShowEveryPalPictureEvenWhenAnUpdateCrossesTheNextDeadline() {
        var host = automaticHost(50);
        host.output = new DisplayOutput(1, 60);
        host.cap = 60;
        host.vblankPeriod = 16_666_667L;
        // A swap occasionally starts us 10 ms late. The update and its
        // picture still fit in one refresh and the panel can catch up.
        host.tickMs = tick -> 10;
        host.drawCost = 5 * MS;
        var outcome = run(host, 5 * SECOND);
        assertEquals(250, outcome.services(), 1);
        assertEquals(0, outcome.unorderedServices());
    }

    @ParameterizedTest @CsvSource({"31333333,1", "31333334,2", "33333333,2"})
    void onlyAnElapsedDeadlineCanJoinTheCurrentWindow(long swapReturn, int expected) {
        var host = automaticHost(60);
        host.tickMs = tick -> 2;
        var runtime = new LiveFrameRuntime(host, () -> now);
        runtime.iterate();
        now = swapReturn;
        var frame = runtime.iterate();
        assertEquals(expected, frame.services(), "the second service becomes due at 33,333,334 ns");
        assertEquals(expected == 2 ? 50_000_000 : 33_333_334, frame.wakeAtNanos());
        assertEquals(0, runtime.iterate().services(), "time spent in the first update counts once");
    }

    @Test void automaticRecoveryStopsWhenServiceWorkAlreadyFillsThePeriod() {
        var host = automaticHost(60);
        host.tickMs = tick -> 22;
        host.drawCost = 20 * MS;
        var runtime = new LiveFrameRuntime(host, () -> now);
        var first = runtime.iterate();
        now = Math.max(now, first.wakeAtNanos());
        for (int i = 0; i < 15; i++) {
            var frame = runtime.iterate();
            assertEquals(1, frame.services(), "poll again instead of compounding an update bottleneck");
            assertTrue(frame.presented());
            assertEquals(0, runtime.statistics().pendingTicks());
        }
        assertTrue(runtime.statistics().discardedWallNanos() > 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"capture", "screenshot", "individual", "cap", "pacing", "pause"})
    void anIndividualPictureRequestDuringRecoveryStopsAtThatService(String request) {
        var host = automaticHost(60);
        var runtime = new LiveFrameRuntime(host, () -> now);
        runtime.iterate();
        host.requests.clear();
        host.tickMs = tick -> {
            switch (request) {
                case "capture" -> host.capture = true;
                case "screenshot" -> host.screenshot = true;
                case "individual" -> host.individual = true;
                case "cap" -> host.automatic = false;
                case "pacing" -> host.pacing = DisplayPacing.EXACT;
                case "pause" -> host.paused = true;
            }
            return 0;
        };
        now += 50 * MS;
        var frame = runtime.iterate();
        assertEquals(1, frame.services());
        assertTrue(frame.presented());
        assertEquals(1, host.requests.size());
        assertEquals(request.equals("capture"), host.requests.getFirst().capture());
        assertEquals(0, runtime.statistics().pendingTicks());
        assertEquals(0, runtime.statistics().recoveredServices());
    }

    @Test void anIndividualPictureCannotLeaveLockedRecoveryForTheNextForwardUpdate() {
        var host = automaticHost(60);
        host.output = new DisplayOutput(1, 60);
        host.vblankPeriod = 16_666_667;
        var runtime = start(host);
        drive(runtime, host, 3 * SECOND);
        assertEquals("LOCKED", runtime.statistics().cadence());
        host.individual = true;
        host.drawCost = 42 * MS;
        assertEquals(1, runtime.iterate().services());
        host.individual = false;
        host.drawCost = 0;
        assertEquals(1, runtime.iterate().services(), "a reverse picture owns its whole display interval");
        assertEquals(0, runtime.statistics().recoveredServices());
    }

    @Test void recoveryClearsExcessDebtWithoutRepayingADebuggerPause() {
        var host = automaticHost(60);
        var runtime = new LiveFrameRuntime(host, () -> now);
        runtime.iterate();
        now += 100 * MS;
        assertEquals(4, runtime.iterate().services());
        assertEquals(3, runtime.statistics().recoveredServices());
        assertEquals(33_333_333, runtime.statistics().discardedWallNanos());
        assertEquals(0, runtime.iterate().services());
        now += 5 * SECOND;
        assertEquals(1, runtime.iterate().services());
        assertEquals(0, runtime.statistics().pendingTicks());
        assertEquals(0, runtime.iterate().services());
        assertEquals(3, runtime.statistics().recoveredServices());
    }

    @Test void autoCapWithExactPacingKeepsStrictPictureDelivery() {
        var host = automaticHost(60);
        host.pacing = DisplayPacing.EXACT;
        var runtime = new LiveFrameRuntime(host, () -> now);
        runtime.iterate();
        now += 50 * MS;
        var frame = runtime.iterate();
        assertEquals(1, frame.services());
        assertTrue(frame.presented());
        assertEquals(33_333_333, runtime.statistics().discardedWallNanos());
        assertEquals(0, runtime.statistics().recoveredServices());
    }

    @Test void recoveryDropsHostInterpolationButKeepsTheNativeGameSpeedRemainder() {
        var host = automaticHost(60);
        host.output = new DisplayOutput(1, 144);
        host.cap = 144;
        host.interpolation = true;
        var runtime = new LiveFrameRuntime(host, () -> now);
        runtime.iterate();

        now += 50 * MS;
        var recovered = runtime.iterate();
        assertEquals(3, recovered.services());
        assertEquals(List.of(false, false, false), host.retained);
        assertEquals(PictureSelection.LATEST, host.requests.getLast().selection());
        now = recovered.wakeAtNanos();
        assertEquals(1, runtime.iterate().services());
        assertTrue(host.retained.getLast(), "an isolated delay does not disable interpolation");

        host.quarterSpeed = true;
        now += 50 * MS;
        assertEquals(3, runtime.iterate().services());
        assertEquals(PictureSelection.between(0.75), host.requests.getLast().selection());
        assertFalse(host.retained.getLast());
    }

    @Test void optionalRedrawsThatWouldDelayTheNextServiceAreSkipped() {
        // 7 ms service and 5 ms picture fit one 16.7 ms period, but not a 144 Hz redraw as well.
        var host = new LoadedHost();
        host.tickMs = tick -> 7;
        host.drawCost = 5 * MS;
        var outcome = run(host, 10 * SECOND);
        assertEquals(0, outcome.unorderedServices());
        assertEquals(0, outcome.lateServices(), () -> "optional redraws delayed services: " + outcome);
        assertTrue(outcome.lostServices() <= 1, () -> "play slowed: " + outcome);
    }

    @Test void repeatedLateServicesSuspendInterpolationAndKeepEveryRequiredPicture() {
        // Interpolation history makes a spiky 11-15 ms service plus a 4 ms picture overrun the period.
        var host = new LoadedHost();
        host.tickMs = tick -> tick % 4 == 0 ? 15 : 11;
        host.historyCost = 3 * MS;
        host.drawCost = 4 * MS;
        var outcome = run(host, 10 * SECOND);
        assertEquals(0, outcome.unorderedServices());
        assertTrue(outcome.lateServices() <= InterpolationLoadPolicy.MISSES_TO_SUSPEND,
                () -> "suspension must stop the late streak: " + outcome);
        assertTrue(outcome.lostServices() <= InterpolationLoadPolicy.MISSES_TO_SUSPEND, () -> "play slowed: " + outcome);
        assertFalse(host.retained.getLast(), "insufficient headroom keeps interpolation suspended");
    }

    @Test void sustainedHeadroomRestoresInterpolationAfterTransientLoad() {
        var host = new LoadedHost();
        host.tickMs = tick -> tick < 180 ? 14 : 2;
        host.historyCost = 3 * MS;
        host.drawCost = 2 * MS;
        var outcome = run(host, 10 * SECOND);
        assertEquals(0, outcome.unorderedServices());
        assertTrue(host.retained.subList(0, 180).contains(false), "load suspended interpolation");
        assertTrue(host.retained.getLast(), "headroom restored interpolation");
        assertTrue(outcome.blended() > 0);
    }

    @Test void screenshotsCaptureAndNativeGameSpeedPicturesAreNeverShed() {
        var host = new LoadedHost();
        host.tickMs = tick -> tick % 4 == 0 ? 15 : 11;
        host.historyCost = 3 * MS;
        host.drawCost = 4 * MS;
        host.quarterSpeed = true;
        now = 0;
        var runtime = new LiveFrameRuntime(host, () -> now);
        var last = runtime.iterate();
        while (last.wakeAtNanos() <= 3 * SECOND) {
            now = Math.max(now, last.wakeAtNanos());
            last = runtime.iterate();
        }
        assertFalse(host.retained.getLast());
        assertEquals(LiveFrameRuntime.InterpolationStatus.LOAD, runtime.statistics().interpolation(),
                "a native Game Speed picture does not hide the load suspension");
        // Native Game Speed phase still selects each suspended service's required picture.
        var selection = assertInstanceOf(PictureSelection.Between.class, host.requests.getLast().selection());
        assertEquals(0, (selection.alpha() * 4) % 1, 1e-9);

        host.screenshot = true;
        int before = host.requests.size();
        now = Math.max(now, last.wakeAtNanos());
        runtime.iterate();
        assertEquals(before + 1, host.requests.size(), "a pending screenshot always draws");
        assertEquals(PictureSelection.LATEST, host.requests.getLast().selection());

        host.capture = true;
        for (int i = 0; i < 6; i++) {
            now = Math.max(now, last.wakeAtNanos());
            last = runtime.iterate();
            if (last.services() > 0) {
                assertInstanceOf(LivePictureRequest.CaptureLatest.class, host.requests.getLast());
            }
        }
    }

    /** Reviewed repro: a 75 Hz blocking swap made an admitted optional picture return after the next service. */
    @Test void blockingSwapsNeverDelayTheNextService() {
        for (var output : List.of(new DisplayOutput(1, 75), DisplayOutput.UNKNOWN)) {
            var host = new LoadedHost();
            host.cap = 130;
            host.output = output;
            host.vblankPhase = 4 * MS;
            host.vblankPeriod = SECOND / 75;
            host.tickMs = tick -> 0;
            host.historyCost = 300_000;
            host.drawCost = 300_000;
            var outcome = run(host, 5 * SECOND);
            assertEquals(0, outcome.unorderedServices());
            assertEquals(0, outcome.delayedServices(),
                    () -> output + ": an optional picture's blocking swap delayed a service: " + outcome);
            if (output.windowRefreshHz() == 0) {
                assertEquals(0, outcome.optionalPictures());
            }
            assertTrue(host.retained.getLast(), "no host load, so interpolation stays active");
        }
    }

    @Test void fastBlockingPanelsKeepOptionalPictures() {
        for (int refresh : new int[] {144, 240}) {
            var host = new LoadedHost();
            host.cap = refresh;
            host.output = new DisplayOutput(1, refresh);
            host.vblankPeriod = SECOND / refresh;
            host.tickMs = tick -> 1;
            host.drawCost = 300_000;
            var outcome = run(host, 5 * SECOND);
            assertTrue(outcome.maxServiceDelayNanos() < MS / 10, () -> refresh + " Hz: " + outcome);
            // One region period holds at least one optional picture between required pictures.
            assertTrue(outcome.optionalPictures() >= outcome.services() - 1, () -> refresh + " Hz: " + outcome);
        }
    }

    /** A blend is worth drawing only when it fits. A 3D special stage has something new for every refresh. */
    @ParameterizedTest @CsvSource({"120,120", "120,119.88", "144,144", "144,143.86", "165,165", "240,240"})
    void aSceneThatShowsAnyMomentHasAPictureForEveryRefresh(int advertised, double refresh) {
        var host = flowingHost(advertised, refresh);
        host.drawCost = 2 * MS;
        var outcome = run(host, 10 * SECOND);
        assertEquals(0, outcome.lostServices(), 1, () -> "play slowed: " + outcome);
        assertEquals(0, outcome.unorderedServices());
        assertEquals(10 * refresh, host.requests.size(), 0.005 * 10 * refresh);
        assertTrue(host.retained.getLast(), "a swap that holds up a service is not a lack of time");
    }

    @ParameterizedTest @ValueSource(ints = {9, 12})
    void aSceneThatShowsAnyMomentKeepsItsServicePicturesWhenDrawingIsSlow(int drawMs) {
        var host = flowingHost(144, 144);
        host.drawCost = drawMs * MS;
        var outcome = run(host, 10 * SECOND);
        assertEquals(0, outcome.lostServices(), 3, () -> "play slowed: " + outcome);
        assertTrue(host.requests.size() >= 0.98 * outcome.services(), () -> host.requests.size() + " pictures: " + outcome);
    }

    private LoadedHost flowingHost(int advertised, double refresh) {
        var host = new LoadedHost();
        host.anyMoment = host.automatic = true;
        host.pacing = DisplayPacing.AUTO;
        host.cap = advertised;
        host.output = new DisplayOutput(1, advertised);
        host.vblankPeriod = Math.round(SECOND / refresh);
        host.tickMs = tick -> 1;
        return host;
    }

    @Test void outputChangeWithAFixedCapStartsLoadHistoryAfresh() {
        var host = new LoadedHost();
        host.output = new DisplayOutput(1, 144);
        host.tickMs = tick -> tick % 4 == 0 ? 15 : 11;
        host.historyCost = 3 * MS;
        host.drawCost = 4 * MS;
        var runtime = start(host);
        drive(runtime, host, 3 * SECOND);
        assertFalse(host.retained.getLast(), "load suspended interpolation");
        host.tickMs = tick -> 2;
        host.output = new DisplayOutput(2, 240);
        int first = host.retained.size();
        drive(runtime, host, now + 100 * MS);
        assertTrue(host.retained.get(first), "a new output does not inherit the old suspension");
    }

    @Test void unfocusedPausedOrCapturedTimeIsNotHeadroom() {
        for (String gap : List.of("unfocused", "paused", "capture")) {
            var host = new LoadedHost();
            host.tickMs = tick -> tick % 4 == 0 ? 15 : 11;
            host.historyCost = 3 * MS;
            host.drawCost = 4 * MS;
            var runtime = start(host);
            drive(runtime, host, 3 * SECOND);
            assertFalse(host.retained.getLast(), gap + ": load suspended interpolation");
            host.tickMs = tick -> 2;
            setGap(host, gap, true);
            drive(runtime, host, now + 3 * SECOND);
            setGap(host, gap, false);
            int resumed = host.retained.size();
            long resumedAt = now;
            drive(runtime, host, resumedAt + InterpolationLoadPolicy.FIRST_HOLD_NANOS - 100 * MS);
            assertFalse(host.retained.subList(resumed, host.retained.size()).contains(true),
                    gap + ": interpolation restored without a full eligible hold");
            drive(runtime, host, resumedAt + 3 * SECOND);
            assertTrue(host.retained.getLast(), gap + ": sustained eligible headroom restores interpolation");
        }
    }

    private static void setGap(LoadedHost host, String gap, boolean on) {
        switch (gap) {
            case "unfocused" -> host.focused = !on;
            case "paused" -> host.paused = on;
            default -> host.capture = on;
        }
    }

    private LiveFrameRuntime.Iteration last;

    private LiveFrameRuntime start(LoadedHost host) {
        now = 0;
        var runtime = new LiveFrameRuntime(host, () -> now);
        last = runtime.iterate();
        return runtime;
    }

    private void drive(LiveFrameRuntime runtime, LoadedHost host, long until) {
        while (last.wakeAtNanos() <= until) {
            now = Math.max(now, last.wakeAtNanos());
            last = runtime.iterate();
        }
    }

    @Test void policySuspendsOnRepeatMissesOnly() {
        var policy = new InterpolationLoadPolicy();
        policy.observeService(0, true);
        policy.observeService(SECOND / 2, true);
        policy.observeService(SECOND + SECOND / 5, true);
        assertFalse(policy.suspended(), "three misses spread over 1.2 s are not a streak");
        policy.observeService(SECOND + SECOND * 3 / 10, true);
        assertTrue(policy.suspended());
    }

    @Test void policyRestoresAfterSustainedHeadroomAndBacksOffWhenRestorationFails() {
        var policy = new InterpolationLoadPolicy();
        policy.observeDraw(4 * MS);
        suspend(policy, 0);
        long hold = InterpolationLoadPolicy.FIRST_HOLD_NANOS;
        policy.observeHeadroom(MS, 3 * MS);
        policy.observeHeadroom(hold, 3 * MS);
        assertTrue(policy.suspended(), "idle time shorter than one picture is not headroom");
        policy.observeHeadroom(hold + MS, 6 * MS);
        policy.observeHeadroom(2 * hold - MS, 6 * MS);
        assertTrue(policy.suspended(), "a short headroom streak restarted the hold");
        policy.observeHeadroom(2 * hold, 6 * MS);
        assertFalse(policy.suspended());

        long restored = 2 * hold;
        suspend(policy, restored + SECOND);
        assertEquals(2 * hold, policy.holdNanos(), "failed restoration doubles the hold");
        long t = restored + SECOND;
        for (int failures = 0; failures < 6; failures++) {
            policy.observeHeadroom(t, 6 * MS);
            t += policy.holdNanos();
            policy.observeHeadroom(t, 6 * MS);
            assertFalse(policy.suspended());
            suspend(policy, t + MS);
            t += MS;
        }
        assertEquals(InterpolationLoadPolicy.MAX_HOLD_NANOS, policy.holdNanos());

        policy.observeHeadroom(t, 6 * MS);
        t += policy.holdNanos();
        policy.observeHeadroom(t, 6 * MS);
        policy.observeService(t + InterpolationLoadPolicy.PROBATION_NANOS, false);
        assertEquals(InterpolationLoadPolicy.FIRST_HOLD_NANOS, policy.holdNanos(), "a clean probation resets backoff");
    }

    @Test void optionalPictureFitsOnlyWhenDrawPlusABlockingSwapEndsBeforeTheNextService() {
        var policy = new InterpolationLoadPolicy();
        long period = 7 * MS;
        assertFalse(policy.optionalFits(period, period), "an unmeasured draw still pays a blocking swap");
        assertTrue(policy.optionalFits(period + 1, period));
        policy.observeDraw(MS);
        policy.observeSwap(100_000);
        assertFalse(policy.optionalFits(8 * MS, period), "a short measured swap does not shrink the vblank bound");
        assertTrue(policy.optionalFits(8 * MS + 1, period));
        policy.observeSwap(12 * MS);
        assertFalse(policy.optionalFits(13 * MS, period), "a longer measured hold replaces the vblank bound");
        assertTrue(policy.optionalFits(13 * MS + 1, period));
    }

    @Test void shortObservedSwapsDoNotMakeAnUnknownRefreshSafe() {
        var policy = new InterpolationLoadPolicy();
        for (int i = 0; i < 16; i++) policy.observeSwap(0);
        assertFalse(policy.optionalFits(SECOND / 60, 0));
    }

    @Test void interruptedTimeNeitherCountsAsHeadroomNorAgesTheHold() {
        var policy = new InterpolationLoadPolicy();
        policy.observeDraw(MS);
        suspend(policy, 0);
        long hold = InterpolationLoadPolicy.FIRST_HOLD_NANOS;
        policy.observeHeadroom(hold / 2, 6 * MS);
        policy.interrupt();
        // A long gap and its first sample restart the streak.
        policy.observeHeadroom(10 * hold, 6 * MS);
        policy.observeHeadroom(10 * hold + hold - MS, 6 * MS);
        assertTrue(policy.suspended(), "the gap counted as headroom");
        policy.observeHeadroom(11 * hold, 6 * MS);
        assertFalse(policy.suspended());
    }

    private static void suspend(InterpolationLoadPolicy policy, long at) {
        for (int i = InterpolationLoadPolicy.MISSES_TO_SUSPEND - 1; i >= 0; i--) policy.observeService(at - i, true);
        assertTrue(policy.suspended());
    }
}
