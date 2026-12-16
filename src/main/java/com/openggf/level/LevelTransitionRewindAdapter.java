package com.openggf.level;

import com.openggf.game.rewind.RewindSnapshottable;

/** Rewind owner for apparent act, sanctuary state, initial title and deferred fresh-level publication. */
final class LevelTransitionRewindAdapter
        implements RewindSnapshottable<LevelTransitionRewindAdapter.Snapshot> {
    static final String KEY = "level-transition";

    private final LevelTransitionCoordinator transitions;
    private final FreshLevelTransitionBoundaryController freshBoundary;
    private final LevelManager level;

    LevelTransitionRewindAdapter(LevelTransitionCoordinator transitions,
                                 FreshLevelTransitionBoundaryController freshBoundary,
                                 LevelManager level) {
        this.transitions = transitions;
        this.freshBoundary = freshBoundary;
        this.level = level;
    }

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public Snapshot capture() {
        return new Snapshot(transitions.captureSanctuaryRewindState(),
                transitions.captureInitialTitleRewindState(),
                freshBoundary.captureForRewind(), transitions.sceneActExit,
                level.isInitialControllerPollPrimed(), level.getApparentAct());
    }

    @Override
    public void restore(Snapshot snapshot) {
        transitions.restoreSanctuaryRewindState(snapshot.sanctuary());
        transitions.restoreInitialTitleRewindState(snapshot.initialTitle());
        freshBoundary.restoreForRewind(snapshot.freshBoundary());
        transitions.sceneActExit = snapshot.actExit();
        level.setInitialControllerPollPrimed(snapshot.initialControllerPollPrimed());
        level.setApparentAct(snapshot.apparentAct());
    }

    record Snapshot(LevelTransitionCoordinator.SanctuaryRewindState sanctuary,
                    LevelTransitionCoordinator.InitialTitleRewindState initialTitle,
                    FreshLevelTransitionBoundaryController.RewindState freshBoundary,
                    LevelSceneActAccess.Exit actExit, boolean initialControllerPollPrimed,
                    int apparentAct) {}
}
