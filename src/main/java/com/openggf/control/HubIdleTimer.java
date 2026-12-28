package com.openggf.control;

/** Shelf-only input ownership. A wake gesture belongs to the saver through release. */
public final class HubIdleTimer {
    private static final long DELAY_NANOS = 60_000_000_000L;
    // Scroll events have no release. Treat a pause of 150 ms as the end of a trackpad fling.
    private static final long SCROLL_GAP_NANOS = 150_000_000L;
    private long now = Long.MIN_VALUE;
    private long idleSince, lastPass, lastWakeScroll;
    private boolean armed, showing, awaitingRelease, wakingScroll;

    public boolean update(InputHandler input, boolean enabled) {
        now = input.monotonicNanos();
        // A host picker can take over for a while without ticking the shelf.
        if (input.menuFrame - lastPass > 1) reset();
        lastPass = input.menuFrame;
        if (!enabled) {
            reset();
            return false;
        }
        boolean held = input.menuControlsHeld();
        if (held || input.menuActivity()) {
            boolean consume = ownsInput();
            if (wakingScroll && now - lastWakeScroll >= SCROLL_GAP_NANOS) wakingScroll = false;
            if (input.wheel.movedThisPass() && (consume || wakingScroll)) {
                wakingScroll = true;
                lastWakeScroll = now;
            }
            if (consume || wakingScroll) input.wheel.discard();
            awaitingRelease = consume && held;
            showing = false;
            idleSince = now;
            armed = !held;
            return consume;
        }
        if (!armed) {
            awaitingRelease = false;
            idleSince = now;
            armed = true;
        }
        showing = now - idleSince >= DELAY_NANOS;
        return showing;
    }

    public void reset() {
        armed = showing = awaitingRelease = wakingScroll = false;
    }

    public long nowNanos() { return now; }
    public boolean ownsInput() { return showing || awaitingRelease; }
    public boolean showing() { return showing; }
    public double seconds() { return (now - idleSince - DELAY_NANOS) * 1e-9; }
}
