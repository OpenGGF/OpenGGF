package com.openggf.game;

/**
 * Optional capability for level event providers that maintain checkpoint
 * runtime state outside the shared base event counters.
 */
public interface CheckpointRuntimeStateProvider {
    int checkpointDynamicResizeRoutine();

    /** Saved post to reinstate on bonus exit, independent of the interior's live post. */
    default int bonusReturnCheckpointIndex(int savedIndex) { return 0; }
}
