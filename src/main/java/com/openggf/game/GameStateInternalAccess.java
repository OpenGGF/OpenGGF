package com.openggf.game;

import java.util.function.BooleanSupplier;
import com.openggf.util.EngineCallerAccess;

/** Trusted engine access to gravity authority and transient host observations. */
public final class GameStateInternalAccess {
    private GameStateInternalAccess() { }
    public static void bindSignedGravity(GameStateManager manager, BooleanSupplier contribution) {
        if (EngineCallerAccess.callerOutside(GameStateInternalAccess.class).getClassLoader()
                != GameStateInternalAccess.class.getClassLoader()) throw new SecurityException("Engine binding only");
        manager.signedGravityContribution = contribution;
    }

    /** Seed a private game state and preserve live host observations across the rewind bracket. */
    public static Runnable preparePresentationProbe(GameStateManager manager, GameStateManager detached) {
        if (EngineCallerAccess.callerOutside(GameStateInternalAccess.class).getClassLoader()
                != GameStateInternalAccess.class.getClassLoader()) throw new SecurityException("Engine probe only");
        return manager.preparePresentationProbe(detached);
    }

    /** Native flag writers compare/toggle native state, never the composed temporary sign. */
    public static boolean nativeReverseGravity(GameStateManager manager) {
        if (EngineCallerAccess.callerOutside(GameStateInternalAccess.class).getClassLoader()
                != GameStateInternalAccess.class.getClassLoader()) throw new SecurityException("Engine flag access only");
        return manager.nativeReverseGravityActive();
    }
}
