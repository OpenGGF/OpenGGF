package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.game.PlayableEntity;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.graphics.GLCommand;
import com.openggf.tests.TestablePlayableSprite;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestObjectCallbackRouter {
    private static final List<PlayableEntity> NO_SIDEKICKS = List.of();

    @Test
    void nestedDispatchUsesOnlyTheCreatorBoundariesAndRestoresTheOuterOwner() {
        var registry = new RecordingRegistry();
        var manager = manager(registry, SolidExecutionRegistry.inert());
        var router = manager.objectCallbacks();
        var outer = new Probe();
        var nativeChild = new Probe();
        var creatorChild = new Probe();
        var inherited = new Probe();
        router.registerOwnerIfAbsent(outer, "outer");
        router.registerOwnerIfAbsent(creatorChild, "inner");
        nativeChild.action = () -> execute(manager, creatorChild);
        outer.action = () -> {
            execute(manager, nativeChild);
            router.registerInherited(inherited);
        };

        execute(manager, outer);

        assertEquals(List.of("+outer", "+outer", "+inner", "+inner", "-inner", "-inner", "-outer", "-outer"),
                registry.events);
        assertEquals("outer", router.owner(inherited));
        assertEquals(1, nativeChild.updates);
        assertEquals(1, creatorChild.updates);
        var outside = new Probe();
        router.registerInherited(outside);
        assertNull(router.owner(outside));
    }

    @Test
    void creatorFailureCrossesBoundaryAndNativeFailurePropagatesUnwrapped() {
        var registry = new RecordingRegistry();
        var manager = manager(registry, SolidExecutionRegistry.inert());
        var probe = new Probe();
        var failure = new IllegalStateException("from update");
        probe.action = () -> { throw failure; };

        assertSame(failure, assertThrows(IllegalStateException.class, () -> execute(manager, probe)));
        assertTrue(registry.events.isEmpty());

        manager.objectCallbacks().registerOwnerIfAbsent(probe, "creator");
        var aborted = assertThrows(ObjectCallbackAbortException.class, () -> execute(manager, probe));
        assertSame(failure, aborted.getCause());
        assertEquals(List.of("+creator", "+creator", "-creator", "-creator"), registry.events);
    }

    @Test
    void reservationMismatchAbortsReturningCallbackButPreservesThrownFailure() {
        var solids = new DefaultSolidExecutionRegistry();
        var manager = manager(null, solids);
        var probe = new Probe();

        try (var scope = manager.beginInitialProcessSprites(0, null, NO_SIDEKICKS)) {
            probe.action = () -> solids.beginFrame(2, NO_SIDEKICKS);
            assertThrows(ObjectCallbackAbortException.class, () -> execute(manager, probe));
        }

        var failure = new IllegalStateException("update superseded its reservation and threw");
        try (var scope = manager.beginInitialProcessSprites(0, null, NO_SIDEKICKS)) {
            probe.action = () -> {
                solids.beginFrame(3, NO_SIDEKICKS);
                throw failure;
            };
            assertSame(failure, assertThrows(IllegalStateException.class, () -> execute(manager, probe)));
        }
    }

    @Test
    void nativeDispatchAndFramePromotionHaveAFixedAllocationBudget(@TempDir Path tempDir) throws Exception {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean);
        var allocations = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assumeTrue(allocations.isThreadAllocatedMemorySupported() && allocations.isThreadAllocatedMemoryEnabled());

        // Other tests in this Surefire JVM can redefine ObjectManager with Mockito
        // inline. Measure the plain production classes in an uninstrumented JVM.
        var output = tempDir.resolve("allocation-probe.log");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var probe = new ProcessBuilder(java, "-Xint", "--enable-native-access=ALL-UNNAMED",
                "-Djava.io.tmpdir=" + tempDir, "-cp", classPath, getClass().getName())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        try {
            assertTrue(probe.waitFor(30, TimeUnit.SECONDS), "Allocation probe did not exit");
            assertEquals(0, probe.exitValue(), Files.readString(output));
        } finally {
            if (probe.isAlive()) probe.destroyForcibly();
        }
    }

    public static void main(String[] args) {
        var allocations = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        var registry = new RecordingRegistry();
        var manager = manager(registry, SolidExecutionRegistry.inert());
        var solids = new DefaultSolidExecutionRegistry();
        var player = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        List<PlayableEntity> players = List.of(player);
        var standing = new PlayerSolidContactResult(
                ContactKind.TOP, true, false, false, false, null, null, 0);
        var batches = new SolidCheckpointBatch[16];
        for (int i = 0; i < batches.length; i++) {
            batches[i] = new SolidCheckpointBatch(new Probe(), Map.of(player, standing));
        }

        int frames = 4_096;
        var singleBatch = new SolidCheckpointBatch[] {batches[0]};
        exercise(manager, solids, players, batches, frames);
        long singleBytes = allocatedBytes(allocations, manager, solids, players, singleBatch, frames);
        long bytes = allocatedBytes(allocations, manager, solids, players, batches, frames);

        assertTrue(registry.events.isEmpty());
        assertEquals(3 * frames, ((Probe) batches[0].object()).updates);
        assertTrue(solids.previousStanding(batches[0].object(), player).standing());
        // Allow the frame identity and incidental VM overhead. Even one small
        // allocation per dispatched object would exceed this per-frame budget.
        assertTrue(bytes <= 64L * frames, () -> "Allocated " + bytes + " bytes over " + frames + " frames");
        assertTrue(bytes - singleBytes <= 32L * frames,
                () -> "Adding 15 objects per frame allocated " + (bytes - singleBytes) + " additional bytes");
    }

    private static long allocatedBytes(ThreadMXBean allocations, ObjectManager manager,
            DefaultSolidExecutionRegistry solids, List<PlayableEntity> players,
            SolidCheckpointBatch[] batches, int frames) {
        long before = allocations.getCurrentThreadAllocatedBytes();
        exercise(manager, solids, players, batches, frames);
        return allocations.getCurrentThreadAllocatedBytes() - before;
    }

    private static void exercise(ObjectManager manager, DefaultSolidExecutionRegistry solids,
            List<PlayableEntity> players, SolidCheckpointBatch[] batches, int frames) {
        for (int i = 0; i < frames; i++) {
            solids.beginFrame(i, players);
            for (SolidCheckpointBatch batch : batches) {
                execute(manager, batch.object());
                solids.publishCheckpoint(batch);
            }
            solids.finishFrame();
        }
    }

    private static void execute(ObjectManager manager, ObjectInstance object) {
        manager.executeObjectWithSolidContext(object, null, NO_SIDEKICKS, false, false);
    }

    private static ObjectManager manager(ObjectRegistry registry, SolidExecutionRegistry solids) {
        var services = new StubObjectServices() {
            @Override public SolidExecutionRegistry solidExecutionRegistry() { return solids; }
        };
        return new ObjectManager(List.of(), registry, -1, null, null, null, new Camera(), services);
    }

    private static final class RecordingRegistry implements ObjectRegistry, Supplier<ObjectCallbackBoundary> {
        final List<String> events = new ArrayList<>();

        @Override public ObjectInstance create(ObjectSpawn spawn) { throw new UnsupportedOperationException(); }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int id) { return "probe"; }

        @Override
        public ObjectCallbackBoundary get() {
            return new ObjectCallbackBoundary() {
                @Override
                public <T> T call(String owner, Supplier<T> callback) {
                    events.add("+" + owner);
                    try {
                        return callback.get();
                    } catch (IllegalStateException failure) {
                        throw new ObjectCallbackAbortException(owner, failure);
                    } finally {
                        events.add("-" + owner);
                    }
                }
            };
        }
    }

    private static final class Probe implements ObjectInstance {
        Runnable action;
        int updates;

        @Override public ObjectSpawn getSpawn() { return null; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
        @Override public boolean isHighPriority() { return false; }
        @Override public boolean isDestroyed() { return false; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            updates++;
            if (action != null) action.run();
        }
    }
}
