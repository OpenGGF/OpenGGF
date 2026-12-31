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
 * admits services on host time and presents each completed batch at full picture rate.
 * Lower caps thin pictures. {@code Probing} keeps exact services while it measures every
 * swap at the nominated interval. {@code Locked} counts complete display periods.
 * Capture and forced pictures remain explicit per-service exceptions in every cadence.
 * In fully automatic play, overdue services can share a window picture. Every admitted
 * service still runs the complete tick owner. Explicit full rates retain individual pictures.
 */
final class LiveFrameRuntime {
    // Both low caps and automatic recovery bound the work before another input poll.
    static final int MAX_TICKS_PER_BATCH = 4;
    // At most two intervening updates without a picture on a slow phone.
    static final int MOBILE_BATCH = 3;
    static final long MAX_DEBT_NANOS = 250_000_000L;
    // An unfocused window only watches for focus; about 30 polls a second is enough.
    static final long UNFOCUSED_WAIT_NANOS = 33_000_000L;
    private static final long SECOND = 1_000_000_000L;
    private static final long NO_REANCHOR = -1;

    /** One host observation; sampled before the batch and again after every tick and swap. */
    record HostState(int regionHz, int pictureCap, boolean focused, boolean hostPaused,
                     Object boundary, boolean captureActive, boolean forcedPicture,
                     DisplayPacing pacing, DisplayOutput output, boolean speakerRegulated,
                     boolean interpolation, boolean screenshotPending, boolean automaticPictureCap) {
        boolean automaticWindow() {
            return automaticPictureCap && pacing == DisplayPacing.AUTO && focused && !hostPaused
                    && !captureActive && !forcedPicture && !screenshotPending;
        }
    }

    interface Owner {
        HostState hostState();
        /** Called once per admitted service. The iteration's decision tells the owner whether
         * to retain interpolation history after advancing; false drops old history. */
        boolean tick(boolean interpolationActive);
        default int automaticBatchLimit() { return MAX_TICKS_PER_BATCH; }
        /** The scene can show any moment, not only services and blends of two. It then gets one picture for every refresh. */
        default boolean showsAnyMoment() { return false; }
        /** A completed service may require an individual picture, e.g. a reverse selection. */
        default boolean requiresOwnPicture() { return false; }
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
    private long lastWindowDrawNanos;
    private long services, pictures, swaps, discardedWallNanos, lateServices, skippedPictures, recoveredServices;
    private InterpolationStatus interpolationStatus = InterpolationStatus.OFF;
    private long blendedPictures;
    private double lastAlpha = Double.NaN;
    private long rateStart, servicesAtRateStart, picturesAtRateStart, blendedAtRateStart;
    private double servicesPerSecond, picturesPerSecond, blendedPerSecond;
    private long pendingTicks;
    private SwapPacingPolicy swapPacing;
    private HostState measurementHost;
    private PendingPresent pendingPresent;
    private long swapBlockedNanos;

    /** A drawn picture whose swap waits for an even deadline; no later service may be delayed by it. */
    private record PendingPresent(long deadline, long nextTickDeadline) { }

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
            long serviced = clock.getAsLong();
            owner.serviceDevice();
            if (swapPacing != null) swapPacing.observeDevice(clock.getAsLong() - serviced);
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
        pendingPresent = null;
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
        // Load history belongs to one output; a new monitor, mode or rate starts fresh even at a fixed cap.
        boolean outputChanged = output != null && !output.equals(host.output());
        boolean changed = configure(host, outputChanged);
        output = host.output();
        if (changed || outputChanged || !host.interpolation()) load.reset();
        long elapsed = first || changed ? 0 : now - anchor;
        if (!host.equals(measurementHost) || changed || suspended || elapsed < 0
                || boundary != null && !boundary.equals(host.boundary())) {
            swapPacing = new SwapPacingPolicy(host.regionHz(), host.output().windowRefreshHz());
            pendingPresent = null;
            restartRates(now);
            measurementHost = host;
        }
        if (host.focused()) sampleRates(now);
        if (pendingPresent != null) {
            var pending = pendingPresent;
            // The anchor stays put, so the wait still counts toward the next service.
            if (now < pending.deadline()) return new Step(0, false, pending.deadline(), NO_REANCHOR);
            pendingPresent = null;
            // Reading the host state takes time too and can cross the next service, so ask the clock again.
            now = clock.getAsLong();
            elapsed = now - anchor;
            swapPacing.observeWake(now - pending.deadline());
            boolean fits = swapPacing.swapFits(now, pending.nextTickDeadline());
            // A late wake spent the time kept for the swap. Drop this picture, never the next service.
            if (!fits) skippedPictures++;
            if (now < pending.nextTickDeadline()) {
                if (!fits) return new Step(0, false, pending.nextTickDeadline(), NO_REANCHOR);
                long returned = swap();
                policy.observeSwap(returned);
                swapPacing.observeSwap(returned, swapBlockedNanos);
                return new Step(0, true, pending.nextTickDeadline(), NO_REANCHOR);
            }
            // The host woke late. Service due input and audio before replacing the stale picture.
        }
        anchor = now;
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
        return runExact(host, elapsed, changed, outputChanged);
    }

    private Step runExact(HostState host, long elapsed, boolean changed, boolean outputChanged) {
        if (suspended || elapsed < 0 || boundary != null && !boundary.equals(host.boundary())) {
            scheduler.reset();
            elapsed = 0;
            changed = true;
        }
        suspended = false;
        boundary = host.boundary();
        boolean automatic = host.automaticWindow() && !changed && !outputChanged && scheduler.fullPictureRate();
        if (!automatic) lastWindowDrawNanos = 0;
        int limit = automatic ? owner.automaticBatchLimit() : 1;
        boolean mobile = limit == MOBILE_BATCH;
        var batch = scheduler.advance(elapsed, automatic && limit > 1, mobile ? limit : 0);
        boolean recovering = automatic && batch.ticks() > 1;
        discardedWallNanos = saturatedAdd(discardedWallNanos, batch.discardedWallNanos());
        boolean paused = host.hostPaused();
        int allowances = paused ? Math.min(1, batch.ticks()) : batch.ticks();
        if (paused) {
            scheduler.discardWholeTickDebt();
            discardedWallNanos = saturatedAdd(discardedWallNanos,
                    (batch.ticks() - allowances + batch.pendingTicks()) * SECOND / regionHz);
        }
        // Drop optional host interpolation before sharing a window picture.
        boolean governed = usable(host) && !changed && cadence instanceof Exact;
        if (!governed) load.interrupt();
        boolean flowing = governed && !recovering && owner.showsAnyMoment() && load.keepsPace(refreshPeriod(host));
        if ((governed || automatic) && batch.ticks() > 0) {
            // The swap before a service may hold it up by one refresh when every refresh has a picture.
            long grace = Math.max(SECOND / (2L * regionHz), flowing ? refreshPeriod(host) * 5 / 4 : 0);
            boolean late = recovering || batch.discardedWallNanos() > 0 || batch.tickRemainderUnits() / regionHz >= grace;
            if (late) lateServices++;
            if (governed) load.observeService(anchor, late);
        }
        boolean active = governed && !load.suspended() && !recovering;
        long batchStart = anchor;
        int completed = 0;
        boolean drawn = false;
        boolean forcedPicture = false;
        long reanchorDelay = NO_REANCHOR;
        for (int i = 0; i < allowances; i++) {
            if (!owner.tick(active)) return aborted(completed);
            if (automatic && i > 0) recoveredServices++;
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
            if (automatic && !active && completed < limit) {
                long now = clock.getAsLong();
                if (completed < allowances) {
                    if (!canContinueRecovery(host, now - batchStart)) {
                        discardedWallNanos = saturatedAdd(discardedWallNanos,
                                (allowances - completed) * SECOND / regionHz);
                        break;
                    }
                } else if (now - anchor >= batch.nanosUntilTick()
                        && now - batchStart < ceilingPeriod(regionHz)
                        && canContinueRecovery(host, now - batchStart)
                        && !fitsSpareRefresh(host, now - batchStart)) {
                    // A swap can return just before a region deadline. If the update crossed
                    // it, admit the now-due service before paying for another blocking swap.
                    // Less than a period of work can cross at most one additional deadline.
                    batch = scheduler.advance(now - anchor);
                    anchor = now;
                    allowances++;
                }
            }
        }
        if (changed) {
            policy.boundaryChanged();
            swapPacing.reset();
            restartRates(clock.getAsLong());
        }
        // Only a batch that stayed governed measures headroom; a boundary, pause or capture
        // that began during it is a gap in the eligible streak.
        boolean eligible = governed && !changed && usable(host);
        if (governed && !eligible) load.interrupt();
        boolean probing = cadence instanceof Probing;
        // At full rate, a completed batch needs a picture even between render deadlines.
        // A flowing scene keeps to those deadlines alone, so its pictures come evenly.
        // A probe measures every swap, so it presents on each paced return.
        flowing &= active && owner.showsAnyMoment();
        boolean present = probing || changed || forcedPicture || host.screenshotPending()
                || scheduler.fullPictureRate() && completed > 0 && !flowing
                || batch.render() && (unpresented || active && !latestBarrier);
        pendingTicks = changed || paused ? 0 : batch.pendingTicks();
        // Input can start a rewind or recording inside the first service.
        // A protected picture must not leave a burst for its successor.
        if (mobile && pendingTicks > 0 && (owner.requiresOwnPicture()
                || owner.automaticBatchLimit() == 1 || !host.automaticWindow())) {
            discardedWallNanos = saturatedAdd(discardedWallNanos, pendingTicks * SECOND / regionHz);
            scheduler.discardWholeTickDebt();
            pendingTicks = 0;
        }
        long tickDelay = changed ? ceilingPeriod(regionHz) : batch.nanosUntilTick();
        long wake = anchor + (active && !latestBarrier ? Math.min(tickDelay, batch.nanosUntilRender()) : tickDelay);
        if (mobile && completed > 1) skippedPictures += completed - 1;
        if (!present) return new Step(completed, false, wake, reanchorDelay);
        // An optional redraw between services yields when it would delay the next one.
        if (active && !flowing && completed == 0 && !unpresented && !probing && !forcedPicture && !host.screenshotPending()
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
        if (automatic) lastWindowDrawNanos = drawn || changed ? 0 : drawEnded - drawStarted;
        if (!drawn) pictures++;
        if (picture.selection() instanceof PictureSelection.Latest) {
            // Once latest is shown, another blend of this pair would move backwards.
            // Wait for the next service to supply a new pair, even if phase returns earlier.
            latestBarrier = true;
            wake = anchor + tickDelay;
        }
        // Only an ordinary required picture is measured or held. Blends (including a module's own),
        // load-shed interpolation, recovery, stalls, capture and stepping present at once.
        boolean measure = !probing && !governed && !changed && !paused && !recovering && !drawn && !forcedPicture
                && completed == 1 && pendingTicks == 0 && batch.discardedWallNanos() == 0
                && !host.captureActive() && !host.screenshotPending()
                && scheduler.fullPictureRate() && picture.selection() instanceof PictureSelection.Latest;
        if (measure) {
            swapPacing.observeWork(drawEnded - batchStart);
            long nextTick = anchor + tickDelay;
            long deadline = swapPacing.presentDeadline(nextTick - ceilingPeriod(regionHz), nextTick, drawEnded);
            if (deadline > drawEnded) {
                pendingPresent = new PendingPresent(deadline, nextTick);
                return new Step(completed, false, deadline, NO_REANCHOR);
            }
        } else swapPacing.reset();
        long returned = swap();
        if (measure) swapPacing.observeSwap(returned, swapBlockedNanos);
        if (eligible && !drawn) {
            load.observeDraw(drawEnded - drawStarted);
            load.observeSwap(returned - drawEnded);
        }
        if (eligible && completed > 0) load.observeHeadroom(returned, anchor + tickDelay - returned);
        // The picture consumed any forced request; compare later samples with this state.
        if (changed) boundary = owner.hostState().boundary();
        long probeWake = probing ? policy.probeWake(returned, batchStart, wake) : returned;
        switch (policy.observeSwap(returned)) {
            case LOCK -> {
                // Mode switches never spend old debt.
                scheduler.reset();
                pendingTicks = 0;
                cadence = new Locked(((Probing) cadence).interval(), ((Probing) cadence).request());
                return new Step(completed, true, returned, NO_REANCHOR);
            }
            case EXACT -> {
                // Probing never left the host clock. The draw and swap still count
                // towards its next service, including the corresponding audio packet.
                toExact();
                return new Step(completed, true, wake, reanchorDelay);
            }
            default -> { }
        }
        if (!probing) return new Step(completed, true, wake, reanchorDelay);
        // A blocking probe can return just short of the next deadline (even by one
        // nanosecond at 60 Hz). Waiting out the difference avoids a repeated picture
        // followed by two services. Never pace immediate returns into a false lock.
        if (host.automaticWindow() && reanchorDelay == NO_REANCHOR && wake - returned > 0
                && returned > drawEnded) {
            return new Step(completed, true, probeWake, NO_REANCHOR);
        }
        if (reanchorDelay != NO_REANCHOR) anchor = returned;
        return new Step(completed, true, returned, NO_REANCHOR);
    }

    // Only the window picture is shared. Stop recovery when the work budget expires.
    private boolean canContinueRecovery(HostState host, long spent) {
        int limit = owner.automaticBatchLimit();
        // A shared picture still polls input after at most three updates.
        // Give those updates their combined budget, never a fourth update.
        long budget = limit == MOBILE_BATCH ? MOBILE_BATCH * SECOND / regionHz : ceilingPeriod(regionHz);
        return limit > 1 && spent >= 0 && spent < budget && host.automaticWindow()
                && host.regionHz() == regionHz && host.pictureCap() == pictureCap
                && output.equals(host.output()) && boundary.equals(host.boundary()) && !owner.requiresOwnPicture();
    }

    // PAL on a 60 Hz panel can start an update late and still show every picture.
    // Leave a newly crossed deadline for the next poll when the work fits in one
    // refresh. The previous swap's wait is not part of the cost of drawing.
    private boolean fitsSpareRefresh(HostState host, long spent) {
        return host.output().windowRefreshHz() > regionHz && lastWindowDrawNanos > 0
                && lastWindowDrawNanos < refreshPeriod(host) - spent;
    }

    /** A qualified swap drives the next batch. Only Auto can share missed display periods. */
    private Step runLocked(HostState host) {
        boolean changed = suspended || boundary != null && !boundary.equals(host.boundary());
        if (changed) policy.boundaryChanged();
        suspended = false;
        boundary = host.boundary();
        boolean automatic = host.automaticWindow();
        int limit = automatic ? owner.automaticBatchLimit() : 1;
        int due = automatic && limit > 1 ? policy.lockedPeriods() : 1;
        int completed = 0;
        do {
            if (!owner.tick(false)) return aborted(completed);
            if (completed > 0) recoveredServices++;
            services++;
            completed++;
            host = owner.hostState();
        } while (completed < Math.min(due, limit)
                && canContinueRecovery(host, clock.getAsLong() - anchor));
        if (limit == MOBILE_BATCH && completed > 1) skippedPictures += completed - 1;
        if (due > 1) lateServices++;
        if (due > completed) discardedWallNanos = saturatedAdd(discardedWallNanos,
                (long) (due - completed) * SECOND / regionHz);
        boolean changedDuringTick = !boundary.equals(host.boundary());
        swapPacing.reset();
        if (host.forcedPicture() || changedDuringTick || !host.focused()) {
            policy.boundaryChanged();
            restartRates(clock.getAsLong());
        }
        boolean recoverNext = automatic && host.automaticWindow() && !owner.requiresOwnPicture();
        var paced = changed || changedDuringTick || host.screenshotPending() ? null : pacingPicture(host, 0);
        if (!owner.draw(paced == null ? exactPicture(host.captureActive()) : windowPicture(paced))) return aborted(completed);
        pictures++;
        long returned = swap();
        boundary = owner.hostState().boundary();
        pendingTicks = 0;
        if (policy.observeSwap(returned, recoverNext) == DisplayCadencePolicy.Verdict.EXACT) {
            // If the display drifted away while an Auto picture already took
            // a whole period, waiting another period would add a second hitch.
            // Charge only this iteration to the host clock, never older debt.
            boolean chargeLastInterval = recoverNext && !changed && !changedDuringTick
                    && policy.reason() == DisplayCadencePolicy.Reason.OUT_OF_BAND
                    && returned - anchor >= ceilingPeriod(regionHz);
            return rebaseExact(completed, chargeLastInterval ? anchor : returned);
        }
        return new Step(completed, true, returned, NO_REANCHOR);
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
        if (host.output().windowRefreshHz() > 0 && host.output().windowRefreshHz() <= host.regionHz())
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
        servicesPerSecond = (services - servicesAtRateStart) * (double) SECOND / span;
        picturesPerSecond = (pictures - picturesAtRateStart) * (double) SECOND / span;
        blendedPerSecond = (blendedPictures - blendedAtRateStart) * (double) SECOND / span;
        startRateWindow(now);
    }

    /** Focus loss and boundaries start a new window, so idle time never dilutes a rate. */
    private void restartRates(long now) {
        startRateWindow(now);
        servicesPerSecond = picturesPerSecond = blendedPerSecond = 0;
    }

    private void startRateWindow(long now) {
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
        long started = clock.getAsLong();
        owner.swap();
        swaps++;
        unpresented = false;
        long returned = clock.getAsLong();
        swapBlockedNanos = returned - started;
        return returned;
    }

    /** Start the host clock with no service credit from the display. */
    private Step rebaseExact(int completed, long start) {
        cadence = EXACT;
        lastWindowDrawNanos = 0;
        applySwapInterval(1);
        scheduler.reset();
        pendingTicks = 0;
        // Wait for a fresh service before using host phase after a cadence demotion.
        latestBarrier = true;
        anchor = start;
        return new Step(completed, true, start + ceilingPeriod(regionHz), NO_REANCHOR);
    }

    private void toExact() {
        if (cadence instanceof Exact) return;
        if (cadence instanceof Locked) {
            scheduler.reset();
            pendingTicks = 0;
        }
        cadence = EXACT;
        lastWindowDrawNanos = 0;
        policy.release();
        applySwapInterval(1);
    }

    private boolean configure(HostState host, boolean outputChanged) {
        int hz = host.regionHz(), cap = host.pictureCap();
        int refresh = host.output().windowRefreshHz();
        // A known slower panel limits blocking swaps even with a higher configured cap.
        boolean fullRate = cap >= hz
                && (refresh <= 0 || refresh >= hz - DisplayCadencePolicy.REFRESH_TOLERANCE_HZ);
        if (scheduler != null && hz == regionHz && scheduler.fullPictureRate() == fullRate) {
            if (cap == pictureCap) return false;
            // With Auto the cap follows the panel. Changing between full-rate
            // outputs must not drop the service due at the current poll.
            if (outputChanged && host.automaticPictureCap() && fullRate && !(cadence instanceof Locked)) {
                scheduler.resetPresentationRate(cap);
                pictureCap = cap;
                return false;
            }
        }
        regionHz = hz;
        pictureCap = cap;
        scheduler = new FixedSimulationScheduler(hz, cap, MAX_TICKS_PER_BATCH, MAX_DEBT_NANOS, fullRate);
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
        swapPacing.reset();
        pendingPresent = null;
        restartRates(clock.getAsLong());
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
                lateServices, skippedPictures, recoveredServices, interpolationStatus, servicesPerSecond,
                picturesPerSecond, blendedPerSecond, lastAlpha,
                swapPacing == null ? SwapPacingPolicy.Measurement.UNKNOWN : swapPacing.measurement());
    }

    /** Expected longest hold of a blocking swap after a draw, or zero when no refresh is known. */
    private static long refreshPeriod(HostState host) {
        int refresh = host.output().budgetRefreshHz();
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
                      long recoveredServices, InterpolationStatus interpolation,
                      double servicesPerSecond, double picturesPerSecond, double blendedPerSecond,
                      double lastAlpha, SwapPacingPolicy.Measurement swapPacing) {
        String swapIntervalLine() {
            if (Double.isNaN(swapPacing.meanNanos())) return "swap unknown";
            boolean narrow = swapPacing.meanNanos() < 100e6 && swapPacing.spreadNanos() < 100e6;
            return String.format(java.util.Locale.ROOT, narrow ? "swap %.1f+/-%.1fms" : "swap %.0f+/-%.0fms",
                    swapPacing.meanNanos() / 1e6, swapPacing.spreadNanos() / 1e6);
        }
        String vrrLine() {
            return "vrr " + swapPacing.vrr()
                    + (swapPacing.reason() == SwapPacingPolicy.Reason.NO_SWAP_WAIT ? " NOWAIT" : "");
        }
    }

    /** Why window pictures are or are not blended; diagnostics only, never a scheduling input. */
    enum InterpolationStatus {
        OFF, FPS_LIMIT, PANEL_RATE, UNFOCUSED, PAUSED, RECORDING, STEPPING, DISPLAY_LOCKED, BOUNDARY,
        /** Suspended by repeated late services; restores after sustained headroom. */
        LOAD, EXACT_PICTURE, BEHIND, BLENDING
    }
}
