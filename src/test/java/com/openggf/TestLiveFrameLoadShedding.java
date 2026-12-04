package com.openggf;

import com.openggf.configuration.DisplayPacing;
import com.openggf.level.PictureSelection;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Same-load timelines for optional interpolation under host overload. Metrics come only from
 * owner callbacks on a fake monotonic clock, so the scenario runs unchanged against older runtimes.
 */
class TestLiveFrameLoadShedding {
    private static final long SECOND = 1_000_000_000L;
    private static final long MS = 1_000_000L;
    private long now;

    /** Region services, picture work and the costs the host spends on each, in fake host time. */
    private final class LoadedHost implements LiveFrameRuntime.Owner {
        final int hz = 60, cap = 144;
        /** Tick cost from the service index; interpolation history adds {@code historyCost} when active. */
        IntUnaryOperator tickMs = tick -> 0;
        long historyCost, drawCost;
        boolean screenshot, capture, quarterSpeed;
        int ticks;
        final List<Long> tickStarts = new ArrayList<>();
        final List<Boolean> retained = new ArrayList<>();
        final StringBuilder events = new StringBuilder();
        final List<LivePictureRequest> requests = new ArrayList<>();

        public LiveFrameRuntime.HostState hostState() {
            return new LiveFrameRuntime.HostState(hz, cap, true, false, "visit", capture, false,
                    DisplayPacing.EXACT, DisplayOutput.UNKNOWN, true, true, screenshot, false);
        }
        public boolean tick(boolean active) {
            tickStarts.add(now);
            retained.add(active);
            events.append('T');
            now += tickMs.applyAsInt(ticks++) * MS + (active ? historyCost : 0);
            return true;
        }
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
        public void swap() { }
        public void swapInterval(int interval) { assertEquals(1, interval); }
        public void serviceDevice() { }
    }

    /** Host-observable outcome of one timeline. */
    record Outcome(int services, int lostServices, int lateServices, int unorderedServices, int blended) { }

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
        var outcome = new Outcome(host.ticks, (int) (span / period) - host.ticks, late, unordered, blended);
        System.out.println("load-shedding " + outcome + " " + runtime.statistics());
        return outcome;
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
        policy.observePicture(4 * MS);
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

    @Test void optionalPictureFitsOnlyBeforeTheNextService() {
        var policy = new InterpolationLoadPolicy();
        assertTrue(policy.optionalFits(1), "no measurement yet");
        policy.observePicture(4 * MS);
        assertFalse(policy.optionalFits(4 * MS));
        assertTrue(policy.optionalFits(4 * MS + 1));
    }

    private static void suspend(InterpolationLoadPolicy policy, long at) {
        for (int i = InterpolationLoadPolicy.MISSES_TO_SUSPEND - 1; i >= 0; i--) policy.observeService(at - i, true);
        assertTrue(policy.suspended());
    }
}
