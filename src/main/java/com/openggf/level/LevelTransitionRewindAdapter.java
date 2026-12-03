package com.openggf.level;

import com.openggf.game.rewind.RewindSnapshottable;

/** Rewind owner for sanctuary state and deferred fresh-level publication. */
final class LevelTransitionRewindAdapter
        implements RewindSnapshottable<LevelTransitionRewindAdapter.Snapshot> {
    static final String KEY = "level-transition";

    private final LevelTransitionCoordinator transitions;
    private final FreshLevelTransitionBoundaryController freshBoundary;
    private final InitialProcessSpritesLevelManagerBase initialLevel;

    LevelTransitionRewindAdapter(LevelTransitionCoordinator transitions,
                                 FreshLevelTransitionBoundaryController freshBoundary,
                                 InitialProcessSpritesLevelManagerBase initialLevel) {
        this.transitions = transitions;
        this.freshBoundary = freshBoundary;
        this.initialLevel = initialLevel;
    }

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public Snapshot capture() {
        return new Snapshot(transitions.captureSanctuaryRewindState(),
                freshBoundary.captureForRewind(), transitions.sceneActExit,
                initialLevel.isInitialControllerPollPrimed());
    }

    @Override
    public void restore(Snapshot snapshot) {
        transitions.restoreSanctuaryRewindState(snapshot.sanctuary());
        freshBoundary.restoreForRewind(snapshot.freshBoundary());
        transitions.sceneActExit = snapshot.actExit();
        initialLevel.setInitialControllerPollPrimed(snapshot.initialControllerPollPrimed());
    }

    record Snapshot(LevelTransitionCoordinator.SanctuaryRewindState sanctuary,
                    FreshLevelTransitionBoundaryController.RewindState freshBoundary,
                    LevelSceneActAccess.Exit actExit, boolean initialControllerPollPrimed) {}
}
