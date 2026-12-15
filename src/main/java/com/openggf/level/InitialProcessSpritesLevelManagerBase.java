package com.openggf.level;

import com.openggf.game.InitialProcessSpritesLifecycle;

/** Owns the one-shot initial {@code Process_Sprites} lifecycle token. */
public abstract class InitialProcessSpritesLevelManagerBase {
    private final InitialProcessSpritesLifecycleCoordinator lifecycle =
            new InitialProcessSpritesLifecycleCoordinator();
    private boolean initialControllerPollPrimed;

    final boolean isInitialControllerPollPrimed() {
        return initialControllerPollPrimed;
    }

    final void setInitialControllerPollPrimed(boolean primed) {
        initialControllerPollPrimed = primed;
    }

    public final boolean hasPendingInitialProcessSpritesPass() {
        return lifecycle.hasPendingPass();
    }

    public final boolean consumePendingInitialProcessSpritesPass() {
        return consumePendingInitialProcessSpritesPass(this::executeInitialProcessSprites);
    }

    /** Internal native continuation seam; retains the same one-shot authority owner. */
    final boolean consumePendingInitialProcessSpritesPass(Runnable dispatch) {
        return lifecycle.consume(dispatch);
    }

    public final void discardPendingInitialProcessSpritesForStateRestoration() {
        discardInitialProcessSpritesLifecycle();
    }

    public final InitialProcessSpritesLifecycle
            capturePendingInitialProcessSpritesLifecycleForRewind() {
        return lifecycle.captureForRewind();
    }

    public final void restorePendingInitialProcessSpritesLifecycleForRewind(
            InitialProcessSpritesLifecycle lifecycle) {
        this.lifecycle.restoreForRewind(lifecycle);
    }

    final void publishInitialProcessSpritesLifecycle(InitialProcessSpritesLifecycle requested) {
        initialControllerPollPrimed = false;
        lifecycle.publish(requested);
    }

    final void discardInitialProcessSpritesLifecycle() {
        initialControllerPollPrimed = false;
        lifecycle.discard();
    }

    protected abstract void executeInitialProcessSprites();
}
