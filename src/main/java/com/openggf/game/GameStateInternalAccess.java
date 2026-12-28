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

    /** Preserve live host observations while a detached preview restores rewind state. */
    public static Runnable captureHostedBossSignalsForProbe(GameStateManager manager) {
        if (EngineCallerAccess.callerOutside(GameStateInternalAccess.class).getClassLoader()
                != GameStateInternalAccess.class.getClassLoader()) throw new SecurityException("Engine probe only");
        return manager.captureHostedBossSignalsForProbe();
    }

    /** Native flag writers compare/toggle native state, never the composed temporary sign. */
    public static boolean nativeReverseGravity(GameStateManager manager) {
        if (EngineCallerAccess.callerOutside(GameStateInternalAccess.class).getClassLoader()
                != GameStateInternalAccess.class.getClassLoader()) throw new SecurityException("Engine flag access only");
        return manager.nativeReverseGravityActive();
    }
}
