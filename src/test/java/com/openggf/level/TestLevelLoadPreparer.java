package com.openggf.level;

import com.openggf.level.resources.PreparedLevelBuild;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class TestLevelLoadPreparer {
    @Test
    void retirementWaitsUntilRunningBuildReleasesItsResources() throws Exception {
        assertRetirementWaits(false, false);
    }

    @Test
    void interruptedRetirementStillWaitsAndPreservesInterruption() throws Exception {
        assertRetirementWaits(true, false);
    }

    @Test
    void interruptedTakeDrainsItsBuildBeforeSynchronousFallback() throws Exception {
        assertRetirementWaits(true, true);
    }

    private void assertRetirementWaits(boolean interrupted, boolean take) throws Exception {
        LevelLoadPreparer preparer = new LevelLoadPreparer();
        Object owner = new Object();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        CountDownLatch retiring = new CountDownLatch(1);
        try (var caller = Executors.newSingleThreadExecutor()) {
            preparer.prepare(owner, 1, null, () -> {
                started.countDown();
                try {
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                    return mock(PreparedLevelBuild.class);
                } finally {
                    finished.countDown();
                }
            });
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                var retirement = caller.submit(() -> {
                    if (interrupted) Thread.currentThread().interrupt();
                    retiring.countDown();
                    if (take) assertNull(preparer.take(owner, 1, null));
                    else preparer.discard();
                    assertEquals(0, finished.getCount(),
                            "retirement must finish decoding before its caller closes the ROM");
                    assertEquals(interrupted, Thread.currentThread().isInterrupted());
                });
                assertTrue(retiring.await(5, TimeUnit.SECONDS));
                assertThrows(java.util.concurrent.TimeoutException.class,
                        () -> retirement.get(100, TimeUnit.MILLISECONDS));
                release.countDown();
                retirement.get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
                assertTrue(finished.await(5, TimeUnit.SECONDS));
                preparer.discard();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void readyOnlyTransitionFallsBackWhileWorkerStillOwnsItsRom(int requestedLevel) throws Exception {
        LevelLoadPreparer preparer = new LevelLoadPreparer();
        Object owner = new Object();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (var caller = Executors.newSingleThreadExecutor()) {
            preparer.prepare(owner, LevelLoadPreparer.Purpose.ACT_TRANSITION, 1, null, () -> {
                started.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
                return mock(PreparedLevelBuild.class);
            }, true);
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                var take = caller.submit(() -> preparer.take(owner, requestedLevel, null));
                assertNull(take.get(2, TimeUnit.SECONDS));
                assertNull(preparer.pendingPurpose(), "the missed build cannot be installed later");
                assertEquals(0, preparer.installedFromPreparedCount());
            } finally {
                release.countDown();
                preparer.discard();
            }
        }
    }

    @Test
    void unfinishedZoneEntryDoesNotDelayItsSynchronousLoad() throws Exception {
        var preparer = new LevelLoadPreparer();
        var owner = new Object();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var returnBuild = new CountDownLatch(1);
        try (var caller = Executors.newSingleThreadExecutor()) {
            preparer.prepare(owner, LevelLoadPreparer.Purpose.RELOAD, 1, null, () -> {
                started.countDown();
                assertTrue(release.await(5, TimeUnit.SECONDS));
                return mock(PreparedLevelBuild.class);
            }, true);
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                caller.submit(() -> {
                    assertNull(preparer.take(owner, LevelLoadPreparer.Purpose.RELOAD, 1, null, build -> true));
                    preparer.finishFullLoad();
                    assertNull(preparer.pendingPurpose());

                    // A short bonus visit can end with its entry decode still late.
                    // The return must neither wait for it nor queue another build.
                    preparer.prepare(owner, LevelLoadPreparer.Purpose.RELOAD, 2, null, () -> {
                        returnBuild.countDown();
                        return mock(PreparedLevelBuild.class);
                    }, true);
                    assertNull(preparer.pendingPurpose());
                    assertNull(preparer.take(owner, LevelLoadPreparer.Purpose.RELOAD, 2, null, build -> true));
                    preparer.finishFullLoad();
                }).get(2, TimeUnit.SECONDS);
                assertEquals(0, preparer.installedFromPreparedCount());
                var closing = caller.submit(preparer::discard);
                assertThrows(java.util.concurrent.TimeoutException.class, () -> closing.get(100, TimeUnit.MILLISECONDS));
                release.countDown();
                closing.get(2, TimeUnit.SECONDS);
                assertEquals(1, returnBuild.getCount(), "no redundant return build after the synchronous load");
            } finally {
                release.countDown();
                preparer.discard();
            }
        }
    }

    @Test
    void matchingIdentityConsumesTheBuildOnlyOnce() {
        LevelLoadPreparer preparer = new LevelLoadPreparer();
        Object owner = new Object();
        PreparedLevelBuild build = mock(PreparedLevelBuild.class);
        preparer.prepare(owner, 1, "fire", () -> build);
        assertSame(build, preparer.take(owner, 1, "fire"));
        assertNull(preparer.take(owner, 1, "fire"));
    }

    @Test
    void anotherLoaderCannotConsumeAFormerOwnersBuild() {
        LevelLoadPreparer preparer = new LevelLoadPreparer();
        Object owner = new Object();
        preparer.prepare(owner, 1, "fire", () -> mock(PreparedLevelBuild.class));
        assertNull(preparer.take(new Object(), 1, "fire"));
        assertNull(preparer.take(owner, 1, "fire"));
    }

    @Test
    void anotherTargetDiscardsThePendingBuild() {
        LevelLoadPreparer preparer = new LevelLoadPreparer();
        Object owner = new Object();
        preparer.prepare(owner, 1, "fire", () -> mock(PreparedLevelBuild.class));
        assertNull(preparer.take(owner, 2, "fire"));
        assertNull(preparer.take(owner, 1, "fire"));
    }
}
