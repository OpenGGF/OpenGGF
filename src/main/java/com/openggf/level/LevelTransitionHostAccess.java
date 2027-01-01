package com.openggf.level;

/** Internal host and screen-event access to level transitions. */
public final class LevelTransitionHostAccess {
    private LevelTransitionHostAccess() { }

    /** Requests consumed by level admission and the host's ordered fade dispatcher. */
    public static boolean needsHostDispatch(LevelManager level) {
        return level.getTransitions().needsHostDispatch();
    }

    /** Native reloads that scan two disjoint regions of object memory. */
    public static SeamlessLevelTransitionRequest.Builder withAdditionalObjectOffsetRange(
            SeamlessLevelTransitionRequest.Builder builder, int start, int endExclusive) {
        return builder.additionalRomWorldObjectOffsetRange(start, endExclusive);
    }

    /**
     * Whether a transition already in progress freezes the host iteration. A
     * pending bonus request is Restart_level_flag for the object pass that
     * raises it or next runs, and that iteration's LevelLoop tail consumes it
     * (docs/skdisasm/sonic3k.asm:7926-7929), so it must not freeze that pass.
     */
    public static boolean freezesHostIteration(LevelManager level) {
        return level != null && level.isLevelInactiveBeforeObjectPass();
    }
}
