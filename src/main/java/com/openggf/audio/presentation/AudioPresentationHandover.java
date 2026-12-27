package com.openggf.audio.presentation;

import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Lends one audio presentation at a time to a second thread.
 *
 * <p>The host lends the presentation after its update and takes it back before
 * it next touches audio state. In between, the second thread alone owns the
 * sequencer, the sound chips, the PCM history, the command queue and the
 * speaker sink. Nothing is queued further ahead, so the order of operations is
 * the same as when one thread does both.
 *
 * <p>Waiting releases the monitor given here. Pass the object whose
 * synchronized methods the lent work may call.
 */
public final class AudioPresentationHandover {
    private final Object monitor;
    private volatile Worker worker;
    /** Guarded by the monitor; null while the second thread has nothing to do. */
    private FutureTask<Void> work;
    /** Written by the host only. */
    private volatile boolean lent;
    private FutureTask<Void> loan;
    private Runnable completion;

    public AudioPresentationHandover(Object monitor) {
        this.monitor = Objects.requireNonNull(monitor, "monitor");
    }

    /**
     * The thread that owns the running audio work: the lending host while lent
     * work runs, otherwise the calling thread. Ownership checks compare this.
     */
    public static Thread currentOwner() {
        Thread current = Thread.currentThread();
        return current instanceof Worker lentTo ? lentTo.host : current;
    }

    /** Whether the second thread is still busy. Never waits for it. */
    public boolean working() {
        if (!lent) return false;
        synchronized (monitor) {
            return work != null;
        }
    }

    /** Whether lent work has not been taken back yet, finished or not. */
    public boolean lent() {
        return lent;
    }

    /** Starts {@code task} on the second thread; {@code whenTakenBack} runs on the host. */
    public void lend(Runnable task, Runnable whenTakenBack) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(whenTakenBack, "whenTakenBack");
        if (lent) throw new IllegalStateException("audio presentation is already lent");
        Worker target = worker;
        if (target == null) {
            target = new Worker();
            worker = target;
            target.start();
        }
        completion = whenTakenBack;
        loan = new FutureTask<>(task, null);
        synchronized (monitor) {
            target.host = Thread.currentThread();
            work = loan;
            lent = true;
            monitor.notifyAll();
        }
    }

    /**
     * Returns at once unless a presentation is lent. Otherwise waits for it,
     * and on the host also finishes it. A failure of the lent work is raised
     * here, on the host.
     */
    public void takeBack() {
        if (lent) reclaim();
    }

    private void reclaim() {
        Thread caller = Thread.currentThread();
        Worker lentTo = worker;
        if (caller == lentTo) return;
        synchronized (monitor) {
            awaitIdle();
            // Another thread only needs the presentation to be over.
            if (!lent || lentTo == null || caller != lentTo.host) return;
            lent = false;
        }
        requireSuccess(loan);
        completion.run();
    }

    /** Raises what stopped the finished work, as if the host had run it. */
    private static void requireSuccess(FutureTask<Void> finished) {
        try {
            finished.get();
        } catch (ExecutionException stopped) {
            if (stopped.getCause() instanceof RuntimeException unchecked) throw unchecked;
            if (stopped.getCause() instanceof Error error) throw error;
            throw new IllegalStateException(stopped.getCause());
        } catch (InterruptedException e) {
            throw new AssertionError("finished work never waits", e);
        }
    }

    private void awaitIdle() {
        boolean interrupted = false;
        while (work != null) {
            try {
                monitor.wait();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    /** Takes back whatever is lent and ends the second thread. A later loan starts a new one. */
    public void stop() {
        try {
            takeBack();
        } finally {
            synchronized (monitor) {
                Worker ending = worker;
                worker = null;
                if (ending != null) {
                    ending.stopping = true;
                    monitor.notifyAll();
                }
            }
        }
    }

    private final class Worker extends Thread {
        private volatile Thread host;
        /** Guarded by the monitor. */
        private boolean stopping;

        private Worker() {
            super("openggf-audio-presentation");
            setDaemon(true);
            // Late sound is audible; a late picture is one repeated frame.
            setPriority(MAX_PRIORITY);
        }

        @Override
        public void run() {
            while (true) {
                FutureTask<Void> next;
                synchronized (monitor) {
                    while (work == null && !stopping) {
                        try {
                            monitor.wait();
                        } catch (InterruptedException ignored) {
                            // Only stop() ends this thread.
                        }
                    }
                    if (stopping) return;
                    next = work;
                }
                // The task keeps any failure for the host.
                next.run();
                synchronized (monitor) {
                    work = null;
                    monitor.notifyAll();
                }
            }
        }
    }
}
