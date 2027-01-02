package com.openggf.game.session;

import com.openggf.platform.EngineThreads;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Gameplay owns its child processes even if a creator callback is quarantined before close. */
public final class GameplayWorkers implements AutoCloseable {
    private final Set<Process> children = new HashSet<>();
    private boolean closed;

    public synchronized void attach(Process child) {
        if (closed) {
            child.toHandle().destroyForcibly();
            throw new IllegalStateException("Gameplay session ended during startup");
        }
        children.add(child);
    }

    public void release(Process child) {
        try {
            EngineThreads.start("gameplay-worker-stop", () -> {
                try {
                    child.getOutputStream().close();
                    if (!child.waitFor(2, TimeUnit.SECONDS)) child.destroyForcibly();
                } catch (IOException failure) {
                    child.destroyForcibly();
                } catch (InterruptedException interrupted) {
                    child.destroyForcibly();
                    Thread.currentThread().interrupt();
                } finally {
                    synchronized (this) { children.remove(child); }
                }
            });
        } catch (RuntimeException | Error failure) {
            child.toHandle().destroyForcibly();
            throw failure;
        }
    }

    @Override public synchronized void close() {
        closed = true;
        for (var child : children) child.toHandle().destroyForcibly();
        children.clear();
    }
}
