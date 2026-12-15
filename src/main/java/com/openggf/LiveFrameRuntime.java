package com.openggf;

import com.openggf.configuration.DisplayPacing;
import com.openggf.level.PictureSelection;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Window-thread coordinator. Region opportunities admit the existing semantic operation;
 * they are not native gameplay frame identities. Pictures and swaps never admit that operation.
 * Deliberate mutator/movie/trace pacing remains inside the tick owner.
 *
 * <p>The runtime owns its monotonic wall anchor and one service cadence. {@code Exact}
 * admits services on host time and presents each completed service at full picture rate.
 * Lower caps thin pictures. {@code Probing} keeps exact services while it measures every
 * swap at the nominated interval. {@code Locked} runs one service per paced swap.
 * Capture and forced pictures remain explicit per-service exceptions in every cadence.
 * Under host load, {@code Exact} sheds optional interpolation through
 * {@link InterpolationLoadPolicy}; services and their required pictures are never shed.
 */
final class LiveFrameRuntime {
    // Low caps allow bounded catch-up before the host polls again.
    static final int MAX_TICKS_PER_BATCH = 4;
    static final long MAX_DEBT_NANOS = 250_000_000L;
    // An unfocused window only watches for focus; about 30 polls a second is enough.
    static final long UNFOCUSED_WAIT_NANOS = 33_000_000L;
    private static final long SECOND = 1_000_000_000L;
    private static final long NO_REANCHOR = -1;

    /** One host observation; sampled before the batch and again after every tick and swap. */
    record HostState(int regionHz, int pictureCap, boolean focused, boolean hostPaused,
                     Object boundary, boolean captureActive, boolean forcedPicture,
                     DisplayPacing pacing, DisplayOutput output, boolean speakerRegulated,
                     boolean interpolation, boolean screenshotPending, boolean automaticPictureCap) { }

    interface Owner {
        HostState hostState();
        /** Called once per admitted service. The iteration's decision tells the owner whether
         * to retain interpolation history after advancing; false drops old history. */
        boolean tick(boolean interpolationActive);
        /** Fractional Game Speed. Drawn only while the saved interpolation preference is on. */
        default PictureSelection pacingPicture(double hostPhase) { return null; }
        /** A module remainder. Drawn at the region rate even when that preference is off. */
        default PictureSelection modulePicture() { return null; }
        boolean draw(LivePictureRequest picture);
        void swap();
        /** Sole live writer of the window swap interval. */
        void swapInterval(int interval);
        void serviceDevice();
    }

    private sealed interface Cadence permits Exact, Probing, Locked { }
    private record Exact() implements Cadence { }
    private record Probing(int interval, DisplayCadencePolicy.Request request) implements Cadence { }
    private record Locked(int interval, DisplayCadencePolicy.Request request) implements Cadence { }
    private static final Exact EXACT = new Exact();

    private final Owner owner;
    private final LongSupplier clock;
    private final DisplayCadencePolicy policy = new DisplayCadencePolicy();
    private final InterpolationLoadPolicy load = new InterpolationLoadPolicy();
    private Cadence cadence = EXACT;
    private FixedSimulationScheduler scheduler;
    private Object boundary;
    private DisplayOutput output;
    private boolean suspended;
    private boolean unpresented;
    private boolean latestBarrier;
    private int regionHz, pictureCap, swapInterval;
    private long anchor;
    private long services, pictures, swaps, discardedWallNanos, lateServices, skippedPictures;
    private InterpolationStatus interpolationStatus = InterpolationStatus.OFF;
    private long blendedPictures;
    private double lastAlpha = Double.NaN;
    private long rateStart, servicesAtRateStart, picturesAtRateStart, blendedAtRateStart;
    private double servicesPerSecond, picturesPerSecond, blendedPerSecond;
    private long pendingTicks;

    LiveFrameRuntime(Owner owner, LongSupplier monotonicNanos) {
        this.owner = Objects.requireNonNull(owner);
        this.clock = Objects.requireNonNull(monotonicNanos);
    }

    /** Caller polls first, then waits until the returned absolute deadline. */
    Iteration iterate() {
        Step step;
        try {
            step = run();
        } finally {
            owner.serviceDevice();
        }
        if (step.reanchorDelay() == NO_REANCHOR) {
            return new Iteration(step.services(), step.presented(), step.wakeAtNanos());
        }
        // Transition work is excluded from the new boundary; ordinary work and swap time
        // remain part of the following interval.
        anchor = clock.getAsLong();
        return new Iteration(step.services(), step.presented(), anchor + step.reanchorDelay());
    }

    /** Retire pacing debt without using a window or audio device while its surface is absent. */
    void suspendOutput() {
        cadence = EXACT;
        policy.release();
        load.interrupt();
        if (scheduler != null) scheduler.reset();
        swapInterval = 0;
        pendingTicks = 0;
        unpresented = false;
        suspended = true;
    }

    private Step run() {
        long now = clock.getAsLong();
        HostState host = owner.hostState();
        boolean first = scheduler == null;
        boolean changed = configure(host);
        // Load history belongs to one output; a new monitor, mode or rate starts fresh even at a fixed cap.
        boolean outputChanged = output != null && !output.equals(host.output());
        output = host.output();
        if (changed || outputChanged || !host.interpolation()) load.reset();
        long elapsed = first || changed ? 0 : now - anchor;
        anchor = now;
        sampleRates(now);
        if (swapInterval == 0) applySwapInterval(1);
        if (!host.focused()) {
            interpolationStatus = InterpolationStatus.UNFOCUSED;
            load.interrupt();
            toExact();
            scheduler.reset();
            suspended = true;
            pendingTicks = 0;
            return new Step(0, false, now + UNFOCUSED_WAIT_NANOS, NO_REANCHOR);
        }
        boolean usable = usable(host);
        if (usable && (cadence instanceof Locked locked && locked.interval() != 1
                || cadence instanceof Probing probing && probing.interval() != 1)) toExact();
        var request = new DisplayCadencePolicy.Request(host.pacing(), host.speakerRegulated(),
                host.pictureCap(), host.regionHz(), host.output());
        switch (cadence) {
            case Probing probing when changed || !probing.request().equals(request) -> toExact();
            case Locked locked when changed || !locked.request().equals(request) -> toExact();
            default -> { }
        }
        if (cadence instanceof Exact) {
            int interval = policy.nominate(request);
            if (interval > 0 && (!usable || interval == 1)) {
                policy.probe(request, interval);
                applySwapInterval(interval);
                cadence = new Probing(interval, request);
            }
        }
        if (cadence instanceof Locked) {
            load.interrupt();
            interpolationStatus = Objects.requireNonNullElse(inactiveStatus(host), InterpolationStatus.DISPLAY_LOCKED);
            return runLocked(host);
        }
        return runExact(host, elapsed, changed);
    }

    private Step runExact(HostState host, long elapsed, boolean changed) {
        if (suspended || elapsed < 0 || boundary != null && !boundary.equals(host.boundary())) {
            scheduler.reset();
            elapsed = 0;
            changed = true;
        }
        suspended = false;
        boundary = host.boundary();
        var batch = scheduler.advance(elapsed);
        discardedWallNanos = saturatedAdd(discardedWallNanos, batch.discardedWallNanos());
        boolean paused = host.hostPaused();
        int allowances = paused ? Math.min(1, batch.ticks()) : batch.ticks();
        if (paused) {
            scheduler.discardWholeTickDebt();
            discardedWallNanos = saturatedAdd(discardedWallNanos,
                    (batch.ticks() - allowances + batch.pendingTicks()) * SECOND / regionHz);
        }
        // Host load may suspend interpolation, never a service or its required picture.
        boolean governed = usable(host) && !changed && cadence instanceof Exact;
        if (!governed) load.interrupt();
        if (governed && batch.ticks() > 0) {
            boolean late = batch.discardedWallNanos() > 0
                    || batch.tickRemainderUnits() / regionHz >= SECOND / (2L * regionHz);
            if (late) lateServices++;
            load.observeService(anchor, late);
        }
        boolean active = governed && !load.suspended();
        int completed = 0;
        boolean drawn = false;
        boolean forcedPicture = false;
        long reanchorDelay = NO_REANCHOR;
        for (int i = 0; i < allowances; i++) {
            if (!owner.tick(active)) return aborted(completed);
            services++;
            completed++;
            unpresented = true;
            latestBarrier = false;
            drawn = false;
            host = owner.hostState();
            // Capture records each admitted output-time interval. It requires a current
            // post-FINAL picture even when no window swap is due, never another tick.
            forcedPicture |= host.forcedPicture();
            if (host.captureActive() || host.forcedPicture()) {
                latestBarrier = true;
                if (!owner.draw(exactPicture(host.captureActive()))) return aborted(completed);
                pictures++;
                drawn = true;
            }
            if (host.forcedPicture() || !boundary.equals(host.boundary()) || host.regionHz() != regionHz
                    || host.pictureCap() != pictureCap || !host.focused()) {
                scheduler.reset();
                changed = true;
                reanchorDelay = ceilingPeriod(regionHz);
                break;
            }
        }
        if (changed) policy.boundaryChanged();
        // Only a batch that stayed governed measures headroom; a boundary, pause or capture
        // that began during it is a gap in the eligible streak.
        boolean eligible = governed && !changed && usable(host);
        if (governed && !eligible) load.interrupt();
        boolean probing = cadence instanceof Probing;
        // At full rate, a completed service needs a picture even between render deadlines.
        // A probe measures every swap, so it presents on each paced return.
        boolean present = probing || changed || forcedPicture || host.screenshotPending()
                || scheduler.preservesPictures() && completed > 0
                || batch.render() && (unpresented || active && !latestBarrier);
        pendingTicks = changed || paused ? 0 : batch.pendingTicks();
        long tickDelay = changed ? ceilingPeriod(regionHz) : batch.nanosUntilTick();
        long wake = anchor + (active && !latestBarrier ? Math.min(tickDelay, batch.nanosUntilRender()) : tickDelay);
        if (!present) return new Step(completed, false, wake, reanchorDelay);
        // An optional redraw between services yields when it would delay the next one.
        if (active && completed == 0 && !unpresented && !probing && !forcedPicture && !host.screenshotPending()
                && !load.optionalFits(anchor + tickDelay - clock.getAsLong(),
                        refreshPeriod(host))) {
            skippedPictures++;
            return new Step(0, false, anchor + tickDelay, reanchorDelay);
        }
        LivePictureRequest picture = exactPicture(false);
        if (host.screenshotPending() || forcedPicture || changed) latestBarrier = true;
        InterpolationStatus inactive = inactiveStatus(host);
        var paced = !active && !drawn && !latestBarrier ? pacingPicture(host, 0) : null;
        if (paced != null) {
            picture = windowPicture(paced);
            // Fractional Game Speed keeps its native phase; the host blend is still suspended.
            if (governed && load.suspended()) interpolationStatus = InterpolationStatus.LOAD;
        } else if (!active || inactive != null) {
            interpolationStatus = inactive != null ? inactive
                    : changed ? InterpolationStatus.BOUNDARY
                    : governed ? InterpolationStatus.LOAD : InterpolationStatus.DISPLAY_LOCKED;
        } else if (drawn || latestBarrier) {
            interpolationStatus = InterpolationStatus.EXACT_PICTURE;
        } else {
            var phase = scheduler.observePhase(clock.getAsLong() - anchor);
            if (phase instanceof FixedSimulationScheduler.Available available) {
                var selection = pacingPicture(host, available.alpha());
                picture = windowPicture(selection != null ? selection : PictureSelection.between(available.alpha()));
            } else {
                // A completed service can supply a native Game Speed remainder
                // even when host interpolation phase is unavailable.
                var selection = completed > 0 ? pacingPicture(host, 0) : null;
                if (selection != null) {
                    picture = windowPicture(selection);
                } else {
                    interpolationStatus = InterpolationStatus.BEHIND;
                }
            }
        }
        long drawStarted = clock.getAsLong();
        if (!drawn && !owner.draw(picture)) return aborted(completed);
        long drawEnded = clock.getAsLong();
        if (!drawn) pictures++;
        if (picture.selection() instanceof PictureSelection.Latest) {
            // Once latest is shown, another blend of this pair would move backwards.
            // Wait for the next service to supply a new pair, even if phase returns earlier.
            latestBarrier = true;
            wake = anchor + tickDelay;
        }
        long returned = swap();
        if (eligible && !drawn) {
            load.observeDraw(drawEnded - drawStarted);
            load.observeSwap(returned - drawEnded);
        }
        if (eligible && completed > 0) load.observeHeadroom(returned, anchor + tickDelay - returned);
        // The picture consumed any forced request; compare later samples with this state.
        if (changed) boundary = owner.hostState().boundary();
        switch (policy.observeSwap(returned)) {
            case LOCK -> {
                // Mode switches never spend old debt.
                scheduler.reset();
                pendingTicks = 0;
                cadence = new Locked(((Probing) cadence).interval(), ((Probing) cadence).request());
                return new Step(completed, true, returned, NO_REANCHOR);
            }
            case EXACT -> {
                return rebaseExact(completed, returned);
            }
            default -> { }
        }
        if (!probing) return new Step(completed, true, wake, reanchorDelay);
        // A probe wakes on the paced return; a transition still starts the new boundary there.
        if (reanchorDelay != NO_REANCHOR) anchor = returned;
        return new Step(completed, true, returned, NO_REANCHOR);
    }

    /** One service per paced swap; a missed vblank is one slow interval, never a catch-up burst. */
    private Step runLocked(HostState host) {
        boolean changed = suspended || boundary != null && !boundary.equals(host.boundary());
        if (changed) policy.boundaryChanged();
        suspended = false;
        boundary = host.boundary();
        if (!owner.tick(false)) return aborted(0);
        services++;
        host = owner.hostState();
        boolean changedDuringTick = !boundary.equals(host.boundary());
        if (host.forcedPicture() || changedDuringTick) policy.boundaryChanged();
        var paced = changed || changedDuringTick || host.screenshotPending() ? null : pacingPicture(host, 0);
        if (!owner.draw(paced == null ? exactPicture(host.captureActive()) : windowPicture(paced))) return aborted(1);
        pictures++;
        long returned = swap();
        boundary = owner.hostState().boundary();
        pendingTicks = 0;
        if (policy.observeSwap(returned) == DisplayCadencePolicy.Verdict.EXACT) return rebaseExact(1, returned);
        return new Step(1, true, returned, NO_REANCHOR);
    }

    private PictureSelection pacingPicture(HostState host, double hostPhase) {
        if (!host.focused() || host.hostPaused() || host.captureActive() || host.forcedPicture()) return null;
        // Game Speed follows the saved preference, including a toggle that lands
        // during the service. A module remainder is a separate picture and stays
        // on every sample of the frame, including an above-rate redraw.
        if (host.interpolation()) {
            PictureSelection paced = owner.pacingPicture(hostPhase);
            if (paced != null) return paced;
        }
        return owner.modulePicture();
    }

    private LivePictureRequest windowPicture(PictureSelection selection) {
        if (selection instanceof PictureSelection.Between between) {
            interpolationStatus = InterpolationStatus.BLENDING;
            lastAlpha = between.alpha();
            blendedPictures++;
        } else {
            interpolationStatus = InterpolationStatus.EXACT_PICTURE;
        }
        return new LivePictureRequest.Window(selection);
    }

    private static boolean usable(HostState host) {
        return inactiveStatus(host) == null;
    }

    /** The first host reason the window cannot blend, or null when it may. */
    private static InterpolationStatus inactiveStatus(HostState host) {
        if (!host.interpolation()) return InterpolationStatus.OFF;
        if (!host.automaticPictureCap() && host.pictureCap() <= host.regionHz()) return InterpolationStatus.FPS_LIMIT;
        if (host.output().advertisedRefreshHz() > 0 && host.output().advertisedRefreshHz() <= host.regionHz())
            return InterpolationStatus.PANEL_RATE;
        if (host.pictureCap() <= host.regionHz()) return InterpolationStatus.FPS_LIMIT;
        if (host.hostPaused()) return InterpolationStatus.PAUSED;
        if (host.captureActive()) return InterpolationStatus.RECORDING;
        if (host.forcedPicture()) return InterpolationStatus.STEPPING;
        return null;
    }

    /** Diagnostic rates over windows of at least one second of host time. */
    private void sampleRates(long now) {
        long span = now - rateStart;
        if (span < SECOND) return;
        if (rateStart != 0) {
            servicesPerSecond = (services - servicesAtRateStart) * (double) SECOND / span;
            picturesPerSecond = (pictures - picturesAtRateStart) * (double) SECOND / span;
            blendedPerSecond = (blendedPictures - blendedAtRateStart) * (double) SECOND / span;
        }
        rateStart = now;
        servicesAtRateStart = services;
        picturesAtRateStart = pictures;
        blendedAtRateStart = blendedPictures;
    }

    private static LivePictureRequest exactPicture(boolean capture) {
        return capture ? new LivePictureRequest.CaptureLatest()
                : new LivePictureRequest.Window(PictureSelection.LATEST);
    }

    private long swap() {
        owner.swap();
        swaps++;
        unpresented = false;
        return clock.getAsLong();
    }

    /** A demoting swap starts the exact clock; the swap that refused grants no service. */
    private Step rebaseExact(int completed, long returned) {
        cadence = EXACT;
        applySwapInterval(1);
        scheduler.reset();
        pendingTicks = 0;
        // Wait for a fresh service before using host phase after a cadence demotion.
        latestBarrier = true;
        anchor = returned;
        return new Step(completed, true, returned + ceilingPeriod(regionHz), NO_REANCHOR);
    }

    private void toExact() {
        if (cadence instanceof Exact) return;
        cadence = EXACT;
        policy.release();
        applySwapInterval(1);
        scheduler.reset();
        pendingTicks = 0;
    }

    private boolean configure(HostState host) {
        int hz = host.regionHz(), cap = host.pictureCap();
        int refresh = host.output().advertisedRefreshHz();
        // A known slower panel limits blocking swaps even with a higher configured cap.
        boolean preservePictures = cap >= hz
                && (refresh <= 0 || refresh >= hz - DisplayCadencePolicy.REFRESH_TOLERANCE_HZ);
        if (scheduler != null && hz == regionHz && cap == pictureCap && scheduler.preservesPictures() == preservePictures) {
            return false;
        }
        regionHz = hz;
        pictureCap = cap;
        scheduler = new FixedSimulationScheduler(hz, cap, MAX_TICKS_PER_BATCH, MAX_DEBT_NANOS, preservePictures);
        return true;
    }

    private void applySwapInterval(int interval) {
        if (interval == swapInterval) return;
        owner.swapInterval(interval);
        swapInterval = interval;
    }

    private Step aborted(int completed) {
        load.interrupt();
        toExact();
        scheduler.reset();
        scheduler.invalidatePhase();
        latestBarrier = true;
        boundary = null;
        suspended = true;
        pendingTicks = 0;
        return new Step(completed, false, 0, ceilingPeriod(regionHz));
    }

    Statistics statistics() {
        String name = switch (cadence) {
            case Exact exact -> "EXACT";
            case Probing probing -> "PROBING";
            case Locked locked -> "LOCKED";
        };
        return new Statistics(regionHz, pictureCap, name, policy.reason().name(), policy.measuredHz(),
                swapInterval, services, pictures, swaps, pendingTicks, discardedWallNanos,
                lateServices, skippedPictures, interpolationStatus, servicesPerSecond, picturesPerSecond, blendedPerSecond, lastAlpha);
    }

    /** Longest a blocking swap may hold after a draw at the advertised refresh, or zero when unknown. */
    private static long refreshPeriod(HostState host) {
        int refresh = host.output().advertisedRefreshHz();
        return refresh > 0 ? ceilingPeriod(refresh) : 0;
    }

    private static long ceilingPeriod(int hz) { return (SECOND + hz - 1) / hz; }
    private static long saturatedAdd(long a, long b) { return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b; }

    /** Either an absolute wake, or a delay from the completion clock after a transition. */
    private record Step(int services, boolean presented, long wakeAtNanos, long reanchorDelay) { }

    record Iteration(int services, boolean presented, long wakeAtNanos) { }
    record Statistics(int regionHz, int pictureCap, String cadence, String reason, double measuredPresentHz,
                      int swapInterval, long services, long pictures, long swaps,
                      long pendingTicks, long discardedWallNanos, long lateServices, long skippedPictures,
                      InterpolationStatus interpolation,
                      double servicesPerSecond, double picturesPerSecond, double blendedPerSecond,
                      double lastAlpha) { }

    /** Why window pictures are or are not blended; diagnostics only, never a scheduling input. */
    enum InterpolationStatus {
        OFF, FPS_LIMIT, PANEL_RATE, UNFOCUSED, PAUSED, RECORDING, STEPPING, DISPLAY_LOCKED, BOUNDARY,
        /** Suspended by repeated late services; restores after sustained headroom. */
        LOAD, EXACT_PICTURE, BEHIND, BLENDING
    }
}
