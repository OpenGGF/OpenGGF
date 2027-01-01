package com.openggf.level;

import com.openggf.level.resources.PreparedLevelBuild;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Logger;

/**
 * Holds at most one level build running ahead of its install.
 *
 * <p>The build runs on a shared daemon thread and is a pure function of the
 * ROM, so it needs no rewind capture: a rewind that re-runs the transition
 * simply finds the native slot empty and loads synchronously. Native ready-only
 * transitions fall back on their selected frame when the worker is still running.
 * Hosted advances use a separate slot and reserve a completed build before
 * queueing the install. The hosted readiness sample is outside trace replay.
 */
final class LevelLoadPreparer {
    private static final Logger LOGGER = Logger.getLogger(LevelLoadPreparer.class.getName());

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "level-load-preparer");
        thread.setDaemon(true);
        return thread;
    });

    /** Test seam: when false, {@link #prepare} is a no-op and installs load synchronously. */
    private static volatile boolean enabled = true;

    /** What a pending build is for: only a load of the same kind may take it. */
    enum Purpose {
        /** A seamless act transition into the level, after an optional layout mutation. */
        ACT_TRANSITION,
        /** A full load the game has committed to, including a death respawn. */
        RELOAD
    }

    private record Pending(Object owner, Purpose purpose, int levelIndex, String mutationKey,
                           boolean readyOnly, Future<PreparedLevelBuild> future) {
    }

    private Pending pending;
    private Future<?> retirementBarrier;
    private int installedFromPreparedCount;

    static void setEnabledForTests(boolean value) {
        enabled = value;
    }

    /** Starts (or restarts) preparation of {@code levelIndex}, discarding any other pending build. */
    synchronized void prepare(Object owner, int levelIndex, String mutationKey,
                              Callable<PreparedLevelBuild> task) {
        prepare(owner, Purpose.ACT_TRANSITION, levelIndex, mutationKey, task);
    }

    synchronized void prepare(Object owner, Purpose purpose, int levelIndex, String mutationKey,
                              Callable<PreparedLevelBuild> task) {
        prepare(owner, purpose, levelIndex, mutationKey, task, false);
    }

    synchronized void prepare(Object owner, Purpose purpose, int levelIndex, String mutationKey,
                              Callable<PreparedLevelBuild> task, boolean readyOnly) {
        // A missed ready-only decode still owns the single ROM worker. A
        // second fade (e.g. leaving a bonus stage) can fall back immediately
        // without waiting for it here or building up a queue of stale levels.
        if (readyOnly && purpose == Purpose.RELOAD && pending == null
                && retirementBarrier != null && !retirementBarrier.isDone()) {
            return;
        }
        discard();
        if (!enabled) {
            return;
        }
        pending = new Pending(Objects.requireNonNull(owner), Objects.requireNonNull(purpose),
                levelIndex, mutationKey, readyOnly, EXECUTOR.submit(task));
    }

    /**
     * Takes only the owning loader's matching transition build, joining it unless ready-only.
     * Returns {@code null} when nothing was prepared for that index or the
     * build failed; the caller then loads synchronously.
     */
    synchronized PreparedLevelBuild take(Object owner, int levelIndex, String mutationKey) {
        return take(owner, Purpose.ACT_TRANSITION, levelIndex, mutationKey, build -> true);
    }

    /**
     * As {@link #take(Object, int, String)} for a build of {@code purpose}; a finished build
     * that {@code stillValid} rejects is discarded and {@code null} returned.
     */
    synchronized PreparedLevelBuild take(Object owner, Purpose purpose, int levelIndex, String mutationKey,
                                         java.util.function.Predicate<PreparedLevelBuild> stillValid) {
        if (pending == null) {
            return null;
        }
        if (pending.owner() != owner || pending.purpose() != purpose || pending.levelIndex() != levelIndex
                || !Objects.equals(pending.mutationKey(), mutationKey)) {
            if (pending.readyOnly() && pending.purpose() == Purpose.ACT_TRANSITION) {
                retireWithoutWaiting();
            } else if (purpose != Purpose.RELOAD || !pending.readyOnly()) {
                discard();
            }
            return null;
        }
        if (pending.readyOnly() && !pending.future().isDone()) {
            if (purpose == Purpose.ACT_TRANSITION) {
                retireWithoutWaiting();
            }
            return null;
        }
        Pending taken = pending;
        pending = null;
        try {
            PreparedLevelBuild prepared = taken.future().get();
            if (!stillValid.test(prepared)) {
                return null;
            }
            installedFromPreparedCount++;
            return prepared;
        } catch (InterruptedException e) {
            awaitCompletion(taken.future());
            Thread.currentThread().interrupt();
            LOGGER.warning("Prepared level build interrupted; loading synchronously");
            return null;
        } catch (ExecutionException e) {
            LOGGER.warning("Prepared level build failed; loading synchronously: " + e.getCause());
            return null;
        }
    }

    /** Retires pending work of any other purpose than {@code kept}. */
    synchronized void discardUnless(Purpose kept) {
        if (pending != null && pending.purpose() != kept) {
            discard();
        }
    }

    /** Releases a full-load slot without waiting on a missed ready-only build. */
    synchronized void finishFullLoad() {
        // A skipped preparation has no slot. Its predecessor's barrier is
        // still needed by discard() before the ROM can be closed.
        if (pending == null) return;
        if (pending.readyOnly() && !pending.future().isDone()) {
            retireWithoutWaiting();
        } else {
            discard();
        }
    }

    private void retireWithoutWaiting() {
        // Retain only a lifetime barrier on the shared executor. The missed
        // level can be collected, and ROM retirement still waits for its worker.
        if (!pending.future().isDone()) {
            retirementBarrier = EXECUTOR.submit(() -> { });
        }
        pending = null;
    }

    /** Retires pending work before its owner can release the ROM it reads. */
    synchronized void discard() {
        if (pending != null) {
            Pending discarded = pending;
            pending = null;
            awaitCompletion(discarded.future());
        }
        if (retirementBarrier != null) {
            awaitCompletion(retirementBarrier);
            retirementBarrier = null;
        }
    }

    private static void awaitCompletion(Future<?> build) {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    build.get();
                    return;
                } catch (InterruptedException ignored) {
                    interrupted = true;
                } catch (ExecutionException ignored) {
                    return;
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    /** Share the ROM worker with act builds. Publication always checks completion first. */
    static boolean enabled() { return enabled; }

    static <T> CompletableFuture<T> submit(Callable<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.call();
            } catch (Exception failure) {
                throw new CompletionException(failure);
            }
        }, EXECUTOR);
    }

    /** Hosted callers can replace a request without joining either worker. */
    synchronized boolean prepareHostedEncounter(Object owner, int levelIndex, Callable<PreparedLevelBuild> task) {
        retireHostedEncounter();
        if (!enabled) return false;
        var build = submit(task);
        pending = new Pending(owner, Purpose.ACT_TRANSITION, levelIndex, null, true, build);
        return true;
    }

    synchronized void retireHostedEncounter() {
        if (pending != null) retireWithoutWaiting();
    }

    /** Reads only successful completions and leaves the result available for reservation. */
    synchronized PreparedLevelBuild readyHostedEncounter(Object owner, int levelIndex) {
        if (pending == null || pending.owner() != owner || pending.levelIndex() != levelIndex
                || !pending.future().isDone() || pending.future().isCancelled()) {
            return null;
        }
        try {
            return pending.future().get();
        } catch (ExecutionException | InterruptedException failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            return null;
        }
    }

    /** Number of installs served from a prepared build (test observability). */
    synchronized int installedFromPreparedCount() {
        return installedFromPreparedCount;
    }

    /** The purpose of the pending build, or {@code null} when none is pending (test observability). */
    synchronized Purpose pendingPurpose() {
        return pending == null ? null : pending.purpose();
    }
}
