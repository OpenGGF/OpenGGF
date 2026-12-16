package com.openggf.level.resources;

import com.openggf.data.Rom;
import com.openggf.data.RomBorrowedViewAccess;
import com.openggf.data.RomByteReader;
import com.openggf.game.LevelLoadContext;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pure queue/DMA tests: intentionally always-on and ROM-independent. */
class TestKosinskiModuleQueueDmaJournal {
    @Test
    void twoProducersCanCloseTheirViewsBeforeDmaAndRestore() throws Exception {
        // Two short archives, each with four literals and an end marker.
        byte[] bytes = new byte[64];
        byte[] header = {0, 4, 0x2f, 0, 1, 2, 3, 4, 0, (byte) 0xf0, 0};
        System.arraycopy(header, 0, bytes, 0, header.length);
        System.arraycopy(header, 0, bytes, 16, header.length);
        bytes[20] = 9;
        var reader = new RomByteReader(bytes);
        try (Rom host = Rom.fromReader(reader, "fixture"); Rom other = Rom.fromReader(reader, "fixture")) {
            var context = new LevelLoadContext();
            context.setRom(host);
            var queue = new KosinskiModuleQueue();
            byte[] memory = new byte[128];
            queue.bindDmaTarget(new MutableTarget(memory));
            try (var first = context.getRom()) {
                assertTrue(queue.enqueue(first, 0, 0));
            }
            var pending = queue.capture();
            try (var second = context.getRom(); var nested = RomBorrowedViewAccess.borrowedView(second)) {
                assertTrue(queue.enqueue(nested, 16, 64));
            }
            // Even two hosts wrapping the same reader must stay separate.
            try (var foreign = RomBorrowedViewAccess.borrowedView(other)) {
                assertThrows(IllegalArgumentException.class, () -> queue.enqueue(foreign, 16, 96));
            }
            assertEquals(2, queue.queuedArchives().size());
            for (int i = 0; i < 4; i++) queue.processNativeFrame();
            assertArrayEquals(new byte[]{1, 2, 3, 4}, Arrays.copyOf(memory, 4));
            assertArrayEquals(new byte[]{9, 2, 3, 4}, Arrays.copyOfRange(memory, 64, 68));

            queue.restore(pending);
            assertThrows(IllegalArgumentException.class, () -> queue.enqueue(other, 16, 96));
            assertTrue(queue.enqueue(host, 16, 32));
            for (int i = 0; i < 4; i++) queue.processNativeFrame();
            assertArrayEquals(new byte[]{9, 2, 3, 4}, Arrays.copyOfRange(memory, 32, 36));
            assertEquals(KosinskiModuleQueue.Phase.IDLE, queue.phase());
            assertTrue(host.isOpen());
        }
    }

    @Test
    void aClosedProducerCannotIssueMoreWorkOrStrandAnAcceptedArchive() throws Exception {
        byte[] data = {0, 4, 0x2f, 0, 1, 2, 3, 4, 0, (byte) 0xf0, 0};
        try (Rom host = Rom.fromReader(new RomByteReader(data), "closed producer")) {
            var queue = new KosinskiModuleQueue();
            byte[] memory = new byte[32];
            queue.bindDmaTarget(new MutableTarget(memory));
            Rom producer = RomBorrowedViewAccess.borrowedView(host);
            assertTrue(queue.enqueue(producer, 0, 0));
            producer.close();
            assertThrows(java.io.IOException.class, () -> queue.enqueue(producer, 0, 8));
            queue.processNativeFrame();
            queue.processNativeFrame();
            assertArrayEquals(new byte[]{1, 2, 3, 4}, Arrays.copyOf(memory, 4));
            assertTrue(queue.queuedArchives().isEmpty());
        }
    }

    @Test
    void aBufferFailureDoesNotExposeTheHostToTheCreator() {
        var failure = new java.io.IOException("unavailable ROM bytes");
        try (Rom host = new Rom() {
            @Override public boolean isOpen() { return true; }
            @Override public byte[] readAllBytes() throws java.io.IOException { throw failure; }
        }) {
            var context = new LevelLoadContext();
            context.setRom(host);
            assertSame(failure, assertThrows(java.io.IOException.class,
                    () -> RomBorrowedViewAccess.borrowedView(host)));
            assertSame(failure, assertThrows(java.io.UncheckedIOException.class, context::getRom).getCause());
        }
    }

    @Test void unboundHeadlessQueueCompletesBookkeepingWithoutInventingPhysicalReconciliation() {
        byte[] payload={1,2,3,4};
        KosinskiModuleQueue.ArchiveState active=new KosinskiModuleQueue.ArchiveState(
                0x100,0x102,6,4,1,1,2,0x110,true);
        KosinskiModuleQueue queue=new KosinskiModuleQueue();
        queue.restore(new KosinskiModuleQueue.Snapshot(List.of(active),
                KosinskiModuleQueue.Phase.DECOMPRESSION_IN_PROGRESS,payload,List.of(),List.of()));

        queue.processNativeFrame();

        assertTrue(queue.isIdle(),"an unbound headless queue has no physical sink to wait for");
        assertNull(queue.capture().pendingModuleData());
        assertTrue(queue.capture().appliedWrites().isEmpty());
        assertTrue(queue.applyImmediateDma(0x20,new byte[] {9,8}),
                "unbound immediate DMA is successful bookkeeping, not transient sink loss");
        queue.restore(queue.capture());
        queue.processNativeFrame();
        assertTrue(queue.isIdle(),"logical restore must not create an unflushable physical reconcile");
    }


    @Test void confirmedPatternsRefuseMissingTargetsAndRetainOnlyTheSuccessfulPrefixOnThrow() {
        var queue = new KosinskiModuleQueue();
        byte[] first = new byte[32], second = new byte[32];
        Arrays.fill(first, (byte) 0x11); Arrays.fill(second, (byte) 0x22);
        var empty = queue.capture();
        assertFalse(KosModuleTransferAccess.publishPattern(queue, 32, first));
        assertEquals(empty, queue.capture());
        byte[] memory = sequence(128), original = memory.clone();
        boolean[] available = {false};
        var failure = new IllegalStateException("declared physical sink failure");
        queue.bindDmaTarget(new KosinskiModuleQueue.DmaTarget() {
            @Override public boolean isAvailable() { return available[0]; }
            @Override public byte[] read(int address, int length) {
                return Arrays.copyOfRange(memory, address, address + length);
            }
            @Override public void apply(KosinskiModuleQueue.DmaChunk chunk) {
                byte[] data = chunk.data();
                // The second write fails AFTER a partial physical mutation.
                // Rollback receives its distinct original baseline, not this payload.
                if (data[0] == 0x22) {
                    System.arraycopy(data, 0, memory, chunk.destinationVramBytes(), 13);
                    throw failure;
                }
                System.arraycopy(data, 0, memory, chunk.destinationVramBytes(), data.length);
            }
        });
        assertFalse(KosModuleTransferAccess.publishPattern(queue, 32, first));
        assertEquals(empty, queue.capture());
        assertArrayEquals(original, memory);
        available[0] = true;
        assertTrue(KosModuleTransferAccess.publishPattern(queue, 32, first));
        var prefix = queue.capture(); byte[] prefixPixels = memory.clone();
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> KosModuleTransferAccess.publishPattern(queue, 64, second)));
        assertArrayEquals(prefixPixels, memory, "only the unconfirmed second pattern rolls back");
        assertEquals(prefix, queue.capture(), "a throwing write cannot log an intended payload");
        assertArrayEquals(Arrays.copyOfRange(original, 64, 96), Arrays.copyOfRange(memory, 64, 96));
        for (int cycle = 0; cycle < 2; cycle++) {
            queue.restore(empty); assertArrayEquals(original, memory);
            assertTrue(KosModuleTransferAccess.publishPattern(queue, 32, first));
            assertEquals(prefix, queue.capture()); assertArrayEquals(prefixPixels, memory);
        }
    }

    @Test void incompletePatternConfirmationRollsBackWithoutInventingJournalCoverage() {
        var queue = new KosinskiModuleQueue();
        byte[] memory = sequence(96), original = memory.clone(), pattern = new byte[32];
        Arrays.fill(pattern, (byte) 0x6A);
        queue.bindDmaTarget(new KosinskiModuleQueue.DmaTarget() {
            @Override public byte[] read(int address, int length) {
                return Arrays.copyOfRange(memory, address, address + length);
            }
            @Override public void apply(KosinskiModuleQueue.DmaChunk chunk) {
                byte[] data = chunk.data();
                int length = data[0] == 0x6A ? 17 : data.length;
                System.arraycopy(data, 0, memory, chunk.destinationVramBytes(), length);
            }
        });
        var before = queue.capture();
        assertThrows(IllegalStateException.class,
                () -> KosModuleTransferAccess.publishPattern(queue, 32, pattern));
        assertEquals(before, queue.capture()); assertArrayEquals(original, memory);
    }

    @Test void snapshotsUseDeterministicByteValueEqualityInsteadOfArrayIdentity() {
        KosinskiModuleQueue.ArchiveState active=new KosinskiModuleQueue.ArchiveState(
                0x100,0x102,6,4,1,1,2,0x110,true);
        KosinskiModuleQueue.Snapshot first=new KosinskiModuleQueue.Snapshot(List.of(active),
                KosinskiModuleQueue.Phase.DECOMPRESSION_IN_PROGRESS,new byte[] {1,2,3,4},
                List.of(new KosinskiModuleQueue.DmaWriteState(6,new byte[] {9,8})),
                List.of(new KosinskiModuleQueue.DmaWriteState(6,new byte[] {1,2})));
        KosinskiModuleQueue.Snapshot equalCopy=new KosinskiModuleQueue.Snapshot(first.archives(),
                first.phase(),first.pendingModuleData(),first.baselines(),first.appliedWrites());

        assertEquals(first,equalCopy);
        assertEquals(first.hashCode(),equalCopy.hashCode());
    }

    @Test void rewindJournalIsByteAccurateAcrossEveryOverlapShapeAndAliases() {
        for (boolean reverse : new boolean[] {false, true}) {
            byte[] memory = sequence(12);
            byte[] pristine = memory.clone();
            KosinskiModuleQueue queue = new KosinskiModuleQueue();
            MutableTarget target = new MutableTarget(memory);
            queue.bindDmaTarget(target);
            KosinskiModuleQueue.Snapshot before = queue.capture();
            byte[] a = {1, 2, 3, 4}, b = {9, 8, 7, 6};
            if (reverse) { queue.applyImmediateDma(2, b); queue.applyImmediateDma(0, a); }
            else { queue.applyImmediateDma(0, a); queue.applyImmediateDma(2, b); }
            byte[] expected = memory.clone();
            KosinskiModuleQueue.Snapshot overlap = queue.capture();
            a[0] = 99;b[0] = 99;
            queue.applyImmediateDma(0, new byte[] {5, 5});
            queue.applyImmediateDma(0, new byte[] {6, 6, 6, 6, 6, 6});
            KosinskiModuleQueue.Snapshot longer = queue.capture();
            byte[] expectedLonger = memory.clone();
            queue.restore(overlap);assertArrayEquals(expected, memory);
            queue.restore(before);assertArrayEquals(pristine, memory);
            queue.restore(longer);assertArrayEquals(expectedLonger, memory);
            queue.restore(overlap);assertArrayEquals(expected, memory);
            byte[] leaked = overlap.appliedWrites().getFirst().data();leaked[0] ^= 0x7F;
            queue.restore(overlap);assertArrayEquals(expected, memory);
        }
    }

    @Test void completedDmaRetainsPayloadAndNativeQueueStateAcrossLevelGapThenAppliesToNewLevel() {
        byte[] payload = {1, 2, 3, 4};
        KosinskiModuleQueue.ArchiveState active = new KosinskiModuleQueue.ArchiveState(
                0x100, 0x102, 6, 4, 1, 1, 2, 0x110, true);
        KosinskiModuleQueue queue = new KosinskiModuleQueue();
        MutableTarget target = new MutableTarget(null);
        queue.bindDmaTarget(target);
        queue.restore(new KosinskiModuleQueue.Snapshot(List.of(active),
                KosinskiModuleQueue.Phase.DECOMPRESSION_IN_PROGRESS, payload, List.of(), List.of()));

        queue.processNativeFrame();
        assertEquals(KosinskiModuleQueue.Phase.DECOMPRESSION_IN_PROGRESS, queue.phase());
        assertEquals(1, queue.modulesLeft());
        assertArrayEquals(payload, queue.capture().pendingModuleData());
        byte[] newLevel = sequence(16);target.memory = newLevel;
        queue.processNativeFrame();
        assertArrayEquals(payload, Arrays.copyOfRange(newLevel, 6, 10));
        assertTrue(queue.isIdle());
        assertEquals(1, target.applyCount);
    }

    @Test void rewindRestoreDefersPhysicalReconciliationUntilTargetReturnsAndAppliesOnce() {
        byte[] memory = sequence(12);
        KosinskiModuleQueue queue = new KosinskiModuleQueue();
        MutableTarget target = new MutableTarget(memory);queue.bindDmaTarget(target);
        queue.applyImmediateDma(2, new byte[] {1, 1, 1, 1});
        KosinskiModuleQueue.Snapshot first = queue.capture();
        queue.applyImmediateDma(2, new byte[] {2, 2, 2, 2});
        target.memory = null;int appliesBefore = target.applyCount;
        queue.restore(first);
        assertEquals(appliesBefore, target.applyCount);
        target.memory = memory;
        queue.processNativeFrame();
        assertArrayEquals(new byte[] {1,1,1,1}, Arrays.copyOfRange(memory,2,6));
        assertEquals(appliesBefore + 2, target.applyCount,
                "reconciliation writes baseline then captured image exactly once");
        queue.processNativeFrame();assertEquals(appliesBefore + 2, target.applyCount);
    }

    @Test void availableRestoreOfThePendingSnapshotCoalescesToOneBaselineAndImagePair() {
        byte[] memory = sequence(12), pristine = memory.clone();
        KosinskiModuleQueue queue = new KosinskiModuleQueue();
        MutableTarget target = new MutableTarget(memory);queue.bindDmaTarget(target);
        queue.applyImmediateDma(2, new byte[] {1,1,1,1});
        KosinskiModuleQueue.Snapshot snapshotA = queue.capture();
        queue.applyImmediateDma(2, new byte[] {2,2,2,2});

        target.memory = null;
        queue.restore(snapshotA);
        target.memory = memory;target.writes.clear();
        queue.restore(snapshotA);

        assertEquals(2,target.writes.size(),"pending A must not flush before requested A is restored");
        assertArrayEquals(Arrays.copyOfRange(pristine,2,6),target.writes.get(0).data());
        assertArrayEquals(new byte[] {1,1,1,1},target.writes.get(1).data());
        assertArrayEquals(new byte[] {1,1,1,1},Arrays.copyOfRange(memory,2,6));
        queue.processNativeFrame();
        assertEquals(2,target.writes.size(),"native processing must see reconciliation as already complete");

        queue.applyImmediateDma(2,new byte[] {3,3,3,3});
        target.writes.clear();queue.restore(snapshotA);
        assertEquals(2,target.writes.size());
        assertArrayEquals(new byte[] {1,1,1,1},Arrays.copyOfRange(memory,2,6));
    }

    @Test void availableRestoreOfDifferentSnapshotSupersedesPendingImageWithoutPublishingIt() {
        byte[] memory = sequence(12), pristine = memory.clone();
        KosinskiModuleQueue queue = new KosinskiModuleQueue();
        MutableTarget target = new MutableTarget(memory);queue.bindDmaTarget(target);
        queue.applyImmediateDma(2,new byte[] {1,1,1,1});
        KosinskiModuleQueue.Snapshot snapshotA=queue.capture();
        queue.applyImmediateDma(2,new byte[] {2,2,2,2});
        KosinskiModuleQueue.Snapshot snapshotB=queue.capture();
        queue.applyImmediateDma(2,new byte[] {3,3,3,3});

        target.memory=null;queue.restore(snapshotA);
        target.memory=memory;target.writes.clear();queue.restore(snapshotB);

        assertEquals(2,target.writes.size(),"pending A must be superseded, not physically published");
        assertArrayEquals(Arrays.copyOfRange(pristine,2,6),target.writes.get(0).data());
        assertArrayEquals(new byte[] {2,2,2,2},target.writes.get(1).data());
        assertTrue(target.writes.stream().noneMatch(write->Arrays.equals(
                write.data(),new byte[] {1,1,1,1})),"stale pending A image must never reach the target");
        assertArrayEquals(new byte[] {2,2,2,2},Arrays.copyOfRange(memory,2,6));
        assertWriteStatesEqual(snapshotB.baselines(),queue.capture().baselines());
        assertWriteStatesEqual(snapshotB.appliedWrites(),queue.capture().appliedWrites());
        queue.processNativeFrame();assertEquals(2,target.writes.size());

        queue.applyImmediateDma(2,new byte[] {4,4,4,4});
        target.writes.clear();queue.restore(snapshotA);
        assertEquals(2,target.writes.size());
        assertArrayEquals(new byte[] {1,1,1,1},Arrays.copyOfRange(memory,2,6));
    }

    @Test void snapshotKeepsLaterWritesFromOtherPatternOwners() {
        byte[] memory = sequence(16);
        var target = new MutableTarget(memory);
        var queue = new KosinskiModuleQueue();
        queue.bindDmaTarget(target);
        queue.applyImmediateDma(4, new byte[] {1, 2, 3, 4});
        // A later Nemesis PLC or animation owner replaces part of the same VRAM range.
        memory[5] = 9;
        memory[6] = 10;
        var expected = memory.clone();
        var snapshot = queue.capture();
        queue.applyImmediateDma(4, new byte[] {11, 12, 13, 14});
        queue.restore(snapshot);
        assertArrayEquals(expected, memory);
    }

    @Test void checkpointsShareUnchangedSpansAndOwnReusedTargetReadBuffers() {
        byte[] memory = sequence(16);
        var queue = new KosinskiModuleQueue();
        queue.bindDmaTarget(new KosinskiModuleQueue.DmaTarget() {
            private final byte[] readBuffer = new byte[2];

            @Override public byte[] read(int destination, int length) {
                assertEquals(readBuffer.length, length);
                System.arraycopy(memory, destination, readBuffer, 0, length);
                return readBuffer;
            }

            @Override public void apply(KosinskiModuleQueue.DmaChunk chunk) {
                byte[] payload = chunk.data();
                System.arraycopy(payload, 0, memory, chunk.destinationVramBytes(), payload.length);
            }
        });
        queue.applyImmediateDma(2, new byte[] {1, 2});
        queue.applyImmediateDma(8, new byte[] {3, 4});
        var first = queue.capture();
        var again = queue.capture();
        assertSame(first.baselines(), again.baselines());
        assertSame(first.appliedWrites(), again.appliedWrites());
        memory[2] = 9;

        var changed = queue.capture();
        assertSame(first.baselines(), changed.baselines());
        assertSame(first.appliedWrites().get(1), changed.appliedWrites().get(1));
        assertArrayEquals(new byte[] {1, 2}, first.appliedWrites().getFirst().data());
        assertArrayEquals(new byte[] {9, 2}, changed.appliedWrites().getFirst().data());
        queue.restore(first);
        assertArrayEquals(new byte[] {1, 2}, Arrays.copyOfRange(memory, 2, 4));
        assertArrayEquals(new byte[] {3, 4}, Arrays.copyOfRange(memory, 8, 10));
    }

    @Test void restoringCallerBuiltSpansKeepsLastWriteAndCoalescesBridgedRanges() {
        var queue = new KosinskiModuleQueue();
        var writes = List.of(
                new KosinskiModuleQueue.DmaWriteState(6, new byte[] {6, 7}),
                new KosinskiModuleQueue.DmaWriteState(0, new byte[] {0, 1}),
                new KosinskiModuleQueue.DmaWriteState(1, new byte[] {8, 2, 3, 4, 5, 9}));
        queue.restore(new KosinskiModuleQueue.Snapshot(
                List.of(), KosinskiModuleQueue.Phase.IDLE, null, writes, writes));
        var merged = List.of(new KosinskiModuleQueue.DmaWriteState(0, new byte[] {0, 8, 2, 3, 4, 5, 9, 7}));
        var snapshot = queue.capture();
        assertEquals(merged, snapshot.baselines());
        assertEquals(merged, snapshot.appliedWrites());
    }

    @Test void snapshotUsesReplacementLevelPatternMemoryWithoutReapplyingThePreviousActsArt() {
        var target = new MutableTarget(sequence(16));
        var queue = new KosinskiModuleQueue();
        queue.bindDmaTarget(target);
        queue.applyImmediateDma(4, new byte[] {1, 2, 3, 4});
        // A seamless target reload installs a new pattern owner behind the same capability.
        target.memory = new byte[16];
        Arrays.fill(target.memory, (byte) 7);
        var expected = target.memory.clone();
        var snapshot = queue.capture();
        queue.restore(snapshot);
        assertArrayEquals(expected, target.memory);
        assertEquals(snapshot, queue.capture());
    }

    @Test void captureDuringDeferredRestoreKeepsTheRequestedImageUntilItIsPublished() {
        byte[] memory = sequence(16);
        var target = new MutableTarget(memory);
        var queue = new KosinskiModuleQueue();
        queue.bindDmaTarget(target);
        queue.applyImmediateDma(4, new byte[] {1, 2, 3, 4});
        var requested = queue.capture();
        queue.applyImmediateDma(4, new byte[] {5, 6, 7, 8});
        target.memory = null;
        queue.restore(requested);
        assertEquals(requested, queue.capture());
        target.memory = memory;
        assertEquals(requested, queue.capture(), "physical memory still contains the later write");
        queue.processNativeFrame();
        assertArrayEquals(new byte[] {1, 2, 3, 4}, Arrays.copyOfRange(memory, 4, 8));
        assertEquals(requested, queue.capture());
    }

    private static byte[] sequence(int length) {
        byte[] result=new byte[length];for(int i=0;i<length;i++)result[i]=(byte)(0x40+i);return result;
    }

    private static void assertWriteStatesEqual(List<KosinskiModuleQueue.DmaWriteState> expected,
                                               List<KosinskiModuleQueue.DmaWriteState> actual) {
        assertEquals(expected.size(),actual.size());
        for(int i=0;i<expected.size();i++){
            assertEquals(expected.get(i).destinationVramBytes(),actual.get(i).destinationVramBytes());
            assertArrayEquals(expected.get(i).data(),actual.get(i).data());
        }
    }

    private static final class MutableTarget implements KosinskiModuleQueue.DmaTarget {
        byte[] memory;int applyCount;
        final List<KosinskiModuleQueue.DmaWriteState> writes=new java.util.ArrayList<>();
        MutableTarget(byte[] memory){this.memory=memory;}
        @Override public boolean isAvailable(){return memory!=null;}
        @Override public byte[] read(int destination,int length){return Arrays.copyOfRange(memory,destination,destination+length);}
        @Override public void apply(KosinskiModuleQueue.DmaChunk chunk){byte[] data=chunk.data();System.arraycopy(data,0,memory,chunk.destinationVramBytes(),data.length);applyCount++;writes.add(new KosinskiModuleQueue.DmaWriteState(chunk.destinationVramBytes(),data));}
    }
}
