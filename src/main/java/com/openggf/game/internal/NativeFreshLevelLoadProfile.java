package com.openggf.game.internal;

import com.openggf.game.LevelLoadContext;

/** Native Level continuation capability; ordinary decode/restoration uses the immediate profile. */
public interface NativeFreshLevelLoadProfile {
    NativeLevelLoadPlan freshLevelLoadPlan(LevelLoadContext context);
    void serviceLoadZeroRoutineVInt();
    /** This continuation has just returned to a counted title wait, after running its leading pass. */
    default boolean nativeCompletionConsumesTitleRow() { return false; }
    /** Whether the ordinary host iteration resumes this pending load before dispatching gameplay. */
    default boolean resumesPendingLoadBeforeGameplay() { return false; }
    /** Whether this continuation resumes Level on the row of its final results fade wait. */
    default boolean continuesResultsLoadAfterFadeWait() { return false; }
    /** Whether an inactive object-started level request branches at the source loop tail. */
    default boolean startsInactiveLevelRequestsAtLoopTail() { return false; }
}
