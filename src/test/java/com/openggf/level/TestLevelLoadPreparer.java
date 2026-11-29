package com.openggf.level;

import com.openggf.level.resources.PreparedLevelBuild;
import com.openggf.level.objects.AbstractObjectRegistry;
import com.openggf.level.objects.NativeObjectWarmup;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PlaceholderObjectInstance;
import org.junit.jupiter.api.Test;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestLevelLoadPreparer {
    private static boolean selectedClassInitialized;
    private static boolean unplacedClassInitialized;

    @Test
    void warmsOnlyPlacedFactoryClassesWithoutCallingConstructors() {
        Level level = mock(Level.class);
        var spawn = new ObjectSpawn(0, 0, 1, 0, 0, false, 0);
        when(level.getObjects()).thenReturn(List.of(spawn, spawn));
        var registry = new AbstractObjectRegistry() {
            @Override
            protected void registerDefaultFactories() {
                registerFactory(1, nativeFactory(() -> SelectedObject.class,
                        (placement, ignored) -> fail("warmup must not invoke a gameplay factory")));
                registerFactory(2, nativeFactory(() -> UnplacedObject.class,
                        (placement, ignored) -> fail("warmup must not invoke an unplaced factory")));
            }

            @Override public String getPrimaryName(int objectId) { return "test"; }
        };
        assertFalse(selectedClassInitialized, "fixture must start with a cold placed class");
        NativeObjectWarmup.warm(registry, level);
        assertTrue(selectedClassInitialized);
        assertFalse(unplacedClassInitialized);
    }

    private static final class SelectedObject extends PlaceholderObjectInstance {
        static { selectedClassInitialized = true; }
        SelectedObject(ObjectSpawn spawn) { super(spawn, "selected"); }
    }

    private static final class UnplacedObject extends PlaceholderObjectInstance {
        static { unplacedClassInitialized = true; }
        UnplacedObject(ObjectSpawn spawn) { super(spawn, "unplaced"); }
    }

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
