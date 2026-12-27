package com.openggf;

/**
 * Window output observation. The epoch changes when the monitor, window mode or context
 * changes. A window refresh of zero is unknown; the presentation ceiling is only an
 * Auto rendering cap and may cover several possible outputs. The placement refresh belongs
 * to the preferred monitor, which a Wayland window may not be on. None of them claims VRR.
 */
public record DisplayOutput(long epoch, int windowRefreshHz, int presentationCeilingHz, int placementRefreshHz) {
    public DisplayOutput(long epoch, int knownRefreshHz) { this(epoch, knownRefreshHz, knownRefreshHz, knownRefreshHz); }
    static final DisplayOutput UNKNOWN = new DisplayOutput(0, 0);

    /** Refresh a display lock may try. The probe measures it, so a wrong guess is refused there. */
    int lockCandidateHz() { return windowRefreshHz > 0 ? windowRefreshHz : placementRefreshHz; }

    /** Known refresh, or the ceiling as a first estimate that observed swap waits can only raise. */
    int budgetRefreshHz() { return windowRefreshHz > 0 ? windowRefreshHz : presentationCeilingHz; }
}
