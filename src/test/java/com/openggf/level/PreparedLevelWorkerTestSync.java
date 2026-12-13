package com.openggf.level;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keeps unpaced fixtures from racing a production ready-only install. */
public final class PreparedLevelWorkerTestSync {
    private PreparedLevelWorkerTestSync() { }

    public static <T> T assemble(java.util.concurrent.Callable<T> task) throws Exception {
        return LevelLoadPreparer.submit(task).get(10, TimeUnit.SECONDS);
    }

    /** Inject latency ahead of the next build on its real single-thread executor. */
    public static CompletableFuture<Long> delayNextBuild(int millis) {
        if (millis <= 0) return CompletableFuture.completedFuture(0L);
        return LevelLoadPreparer.submit(() -> {
            long start = System.nanoTime();
            TimeUnit.MILLISECONDS.sleep(millis);
            return System.nanoTime() - start;
        });
    }

    /** Blocks this shared worker until the fixture's assertions release it. */
    public static WorkerHold holdWorker() throws InterruptedException {
        WorkerHold hold = new WorkerHold();
        try {
            assertTrue(hold.entered.await(10, TimeUnit.SECONDS), "worker entered the test barrier");
            return hold;
        } catch (InterruptedException | AssertionError failure) {
            hold.close();
            throw failure;
        }
    }

    public static final class WorkerHold implements AutoCloseable {
        private final LevelLoadPreparer worker = new LevelLoadPreparer();
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);

        private WorkerHold() {
            worker.prepare(worker, 0, null, () -> {
                entered.countDown();
                assertTrue(released.await(30, TimeUnit.SECONDS), "fixture released the worker");
                return null;
            });
        }

        @Override public void close() {
            released.countDown();
            worker.discard();
        }
    }

    public static void awaitSubmittedWork() throws InterruptedException {
        var finished = new CountDownLatch(1);
        var barrier = new LevelLoadPreparer();
        barrier.prepare(barrier, 0, null, () -> {
            finished.countDown();
            return null;
        });
        try {
            assertTrue(finished.await(10, TimeUnit.SECONDS), "the prepared level worker completed");
        } finally {
            barrier.discard();
        }
    }
}
