package com.openggf;

import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;

import java.util.function.Consumer;

/** Test bridge for game-package tests that host a run on the production loop. */
public final class HostedRunTestAccess {
    private HostedRunTestAccess() {
    }

    /** {@link GameLoop#beginHostedRun}: hosts {@code host}'s run of {@code spec}. */
    public static void begin(GameLoop loop, RunSpec spec, RunHost host, Consumer<RunEndReason> returnToHost) {
        loop.beginHostedRun(spec, host, returnToHost);
    }
}
