package com.openggf.level;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keeps unpaced fixtures from racing a production ready-only install. */
public final class PreparedLevelWorkerTestSync {
    private PreparedLevelWorkerTestSync() { }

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
