package com.openggf.game.sonic3k.resources;

import com.openggf.data.Rom;
import com.openggf.game.timing.HardwareReadinessAdmissionPolicy;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareTimingSnapshot;
import com.openggf.game.timing.HardwareTimingJob;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.data.compression.KosinskiReader;
import com.openggf.game.resources.QueueDiagnosticSnapshot;
import com.openggf.trace.timing.HardwareCompletionEdge;
import com.openggf.trace.timing.HardwareTimingReplayPort;
import com.openggf.trace.timing.HardwareTimingSchedule;
import com.openggf.trace.timing.TraceHardwareTimingBoundaryObserver;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS3kKosModuleQueue {
    private static final byte[] ABC_KOSM = {
            0x00, 0x03,
            0x17, 0x00,
            'A', 'B', 'C',
            0x00, 0x00, 0x00
    };
    private static final byte[] EMPTY_KOSM = {0x00, 0x00};
    private static final byte[] TWO_MODULE_KOSM = {
            0x10, 0x01,
            0x17, 0x00, 'A', 'B', 'C', 0x00, 0x00, 0x00,
            0, 0, 0, 0, 0, 0, 0, 0,
            0x17, 0x00, 'D', 'E', 'F', 0x00, 0x00, 0x00
    };

    @TempDir
    Path tempDir;

    @Test
    void levelEntryReadinessIncludesDeferredAndUnclaimedFreshWork() throws Exception {
        Path romPath = tempDir.resolve("entry-empty-kosm.gen");
        Files.write(romPath, EMPTY_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kRuntimeArtCoordinator coordinator = new S3kRuntimeArtCoordinator(timing);
            assertTrue(coordinator.levelEntryArtReady());
            coordinator.deferFreshLevelRuntimeArt(rom, 0, 0);
            assertEquals(List.of(), timing.pendingHandles());
            assertFalse(coordinator.levelEntryArtReady(),
                    "a producer can own work before any hardware handle exists");
            var timingBefore = timing.capture();
            var before = coordinator.capture();
            for (int cycle = 0; cycle < 2; cycle++) {
                timing.restore(timingBefore);
                coordinator.restore(before);
                assertFalse(coordinator.levelEntryArtReady());
                coordinator.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);
                assertFalse(coordinator.levelEntryArtReady());
                for (int row = 0; row < 16 && coordinator.moduleQueue().modulesLeft(); row++) {
                    romFrameModuleStep(coordinator.moduleQueue());
                }
                assertFalse(coordinator.moduleQueue().modulesLeft());
                assertFalse(coordinator.moduleQueue().hasPendingPhysicalModules());
                assertFalse(coordinator.levelEntryArtReady(),
                        "prepared terrain must still pass its marked native handoff");
                coordinator.moduleQueue().claimReadyFreshLevelHandoffs();
                assertTrue(coordinator.levelEntryArtReady());
                assertEquals(List.of(), timing.pendingHandles());
            }
        }
    }

    @Test
    void levelEntryReadinessIncludesPreparedParentsAndDirectWork() throws Exception {
        Path romPath = tempDir.resolve("entry-prepared-kosm.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            // Pure queue unit stimulus: defer admission of a real prepared job.
            // This policy supplies no production gameplay or creator readiness.
            timing.beginRecordedAdmission();
            S3kRuntimeArtCoordinator coordinator = new S3kRuntimeArtCoordinator(timing);
            var parent = coordinator.moduleQueue().queue(rom, 0, 0x500);
            assertFalse(coordinator.levelEntryArtReady());
            // An empty parent makes the physical/prepared distinction explicit.
            Path emptyPath = tempDir.resolve("entry-empty-prepared.gen");
            Files.write(emptyPath, EMPTY_KOSM);
            try (Rom empty = new Rom()) {
                assertTrue(empty.open(emptyPath.toString()));
                HardwareTimingService held = new HardwareTimingService();
                held.beginRecordedAdmission();
                S3kRuntimeArtCoordinator prepared = new S3kRuntimeArtCoordinator(held);
                var handle = prepared.moduleQueue().queue(empty, 0, 0x500);
                romFrameModuleStep(prepared.moduleQueue());
                assertFalse(prepared.moduleQueue().hasPendingPhysicalModules());
                assertFalse(prepared.moduleQueue().isReady(handle));
                assertFalse(prepared.levelEntryArtReady());
            }
            HardwareTimingService directTiming = new HardwareTimingService();
            S3kRuntimeArtCoordinator direct = new S3kRuntimeArtCoordinator(directTiming);
            direct.directQueue().queueStandardKos(rom, 2, 0);
            assertFalse(direct.levelEntryArtReady(), "ordinary direct work is part of entry loading");
            assertFalse(coordinator.moduleQueue().isReady(parent));
        }
    }

    @Test
    void levelEntryReadinessQueriesTheNativeProducerWithoutServicingIt() {
        assertTrue(com.openggf.game.RuntimeArtCoordinator.NONE.levelEntryArtReady());
        var producerReady = new java.util.concurrent.atomic.AtomicBoolean();
        HardwareTimingService timing = new HardwareTimingService();
        S3kRuntimeArtCoordinator coordinator = new S3kRuntimeArtCoordinator(timing, producerReady::get);
        assertFalse(coordinator.levelEntryArtReady());
        assertEquals(List.of(), timing.pendingHandles());
        producerReady.set(true);
        assertTrue(coordinator.levelEntryArtReady());
        assertEquals(List.of(), timing.pendingHandles());
    }

    @Test
    void overflowDescribesActualOccupantsWithoutSubmittingOrServicingWork() throws Exception {
        String previous = System.getProperty("openggf.debug.kosm");
        System.setProperty("openggf.debug.kosm", "true");
        try {
            assertOverflowDescribesOccupants(true);
        } finally {
            if (previous == null) System.clearProperty("openggf.debug.kosm");
            else System.setProperty("openggf.debug.kosm", previous);
        }
    }

    @Test
    void overflowOmitsCallerReceiptsUnlessKosmDebuggingIsEnabled() throws Exception {
        String previous = System.getProperty("openggf.debug.kosm");
        System.clearProperty("openggf.debug.kosm");
        try {
            assertOverflowDescribesOccupants(false);
        } finally {
            if (previous != null) System.setProperty("openggf.debug.kosm", previous);
        }
    }

    private void assertOverflowDescribesOccupants(boolean receipts) throws Exception {
        Path romPath = tempDir.resolve("diagnostic-capacity.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosModuleQueue modules = new S3kKosModuleQueue(
                    timing, new S3kKosDecompressionQueue(timing));
            for (int index = 0; index < 4; index++) modules.queue(rom, 0, index);
            var before = timing.pendingHandles();
            var error = assertThrows(IllegalStateException.class, () -> modules.queue(rom, 0, 4));
            assertEquals(before, timing.pendingHandles());
            for (var handle : before) {
                assertTrue(error.getMessage().contains(handle.toString()));
                assertFalse(modules.isReady(handle));
            }
            assertTrue(error.getMessage().contains("sourceAddress=0"));
            assertTrue(error.getMessage().contains("completedModules=0"));
            if (receipts) {
                assertTrue(error.getMessage().contains("submittedAt="));
                assertTrue(error.getMessage().contains("assertOverflowDescribesOccupants"));
            } else {
                assertFalse(error.getMessage().contains("submittedAt="));
                assertTrue(error.getMessage().contains("submission receipt unavailable"));
            }
        }
    }

    @Test
    void sequentialBatchPreflightsEveryArchiveBeforeSubmitting() throws Exception {
        byte[] fixture = new byte[ABC_KOSM.length + 2];
        System.arraycopy(ABC_KOSM, 0, fixture, 0, ABC_KOSM.length);
        Path romPath = tempDir.resolve("atomic-batch.gen");
        Files.write(romPath, fixture);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosModuleQueue modules = new S3kKosModuleQueue(
                    timing, new S3kKosDecompressionQueue(timing));

            assertThrows(java.io.IOException.class, () ->
                    modules.queueSequentialBatch(
                            rom, List.of(0, fixture.length - 1), 0));

            assertEquals(List.of(), timing.pendingHandles(),
                    "a bad second archive must not leave the first parent submitted");
        }
    }

    @Test
    void deferredFreshBatchRetainsRequestUntilTwoQueueSlotsAreAvailable()
            throws Exception {
        byte[] fixture = new byte[ABC_KOSM.length * 5];
        for (int index = 0; index < 5; index++) {
            System.arraycopy(ABC_KOSM, 0, fixture,
                    index * ABC_KOSM.length, ABC_KOSM.length);
        }
        Path romPath = tempDir.resolve("fresh-capacity.gen");
        Files.write(romPath, fixture);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kRuntimeArtCoordinator coordinator =
                    new S3kRuntimeArtCoordinator(timing);
            for (int index = 0; index < 3; index++) {
                coordinator.moduleQueue().queue(
                        rom, index * ABC_KOSM.length, index);
            }
            coordinator.deferFreshLevelRuntimeArt(
                    rom, 3 * ABC_KOSM.length, 4 * ABC_KOSM.length);

            coordinator.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);

            assertEquals(3, timing.pendingHandles().size());
            assertEquals(3 * ABC_KOSM.length,
                    coordinator.capture().deferredPrimarySource());
        }
    }

    @Test
    void replacingAndRewindingDeferredFreshBatchReplaysExactOrdinals()
            throws Exception {
        byte[] fixture = new byte[ABC_KOSM.length * 3];
        for (int index = 0; index < 3; index++) {
            System.arraycopy(ABC_KOSM, 0, fixture,
                    index * ABC_KOSM.length, ABC_KOSM.length);
        }
        Path romPath = tempDir.resolve("fresh-rewind.gen");
        Files.write(romPath, fixture);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kRuntimeArtCoordinator coordinator =
                    new S3kRuntimeArtCoordinator(timing);
            coordinator.deferFreshLevelRuntimeArt(rom, 0, ABC_KOSM.length);
            coordinator.deferFreshLevelRuntimeArt(
                    rom, ABC_KOSM.length, 2 * ABC_KOSM.length);
            HardwareTimingSnapshot timingBefore = timing.capture();
            S3kRuntimeArtCoordinator.Snapshot coordinatorBefore = coordinator.capture();

            coordinator.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);
            List<HardwareWorkHandle> first =
                    coordinator.capture().freshLevelHandoffHandles();

            timing.restore(timingBefore);
            coordinator.restore(coordinatorBefore);
            coordinator.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);

            assertEquals(first,
                    coordinator.capture().freshLevelHandoffHandles());
            assertEquals(List.of(1 * ABC_KOSM.length, 2 * ABC_KOSM.length),
                    timing.capture().jobs().stream()
                            .map(HardwareTimingJob.Snapshot::romSourceAddress)
                            .toList());
        }
    }

    @Test
    void transitionPreflightRejectsInvalidBatchBeforeSubmittingAnyWork() throws Exception {
        byte[] fixture = {
                0x17, 0x00, 'A', 'B', 'C', 0x00, 0x00, 0x00,
                0x17, 0x00, 'D', 'E', 'F', 0x00, 0x00, 0x00
        };
        Path romPath = tempDir.resolve("invalid-transition.gen");
        Files.write(romPath, fixture);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue modules = new S3kKosModuleQueue(timing, direct);

            assertThrows(java.io.IOException.class,
                    () -> S3kKosTransitionPreflight.validate(
                            rom, direct, modules, 0, 8, fixture.length));

            assertEquals(0, timing.pendingHandles().size());
            assertFalse(direct.decompressionsPending());
            assertFalse(modules.modulesLeft());
        }
    }

    @Test
    void modulesLeftRemainsGlobalAfterEarlierParentIsReady() throws Exception {
        byte[] fixture = new byte[ABC_KOSM.length * 2];
        System.arraycopy(ABC_KOSM, 0, fixture, 0, ABC_KOSM.length);
        System.arraycopy(ABC_KOSM, 0, fixture, ABC_KOSM.length, ABC_KOSM.length);
        Path romPath = tempDir.resolve("overlap.gen");
        Files.write(romPath, fixture);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue modules = new S3kKosModuleQueue(timing, direct);
            HardwareWorkHandle first = modules.queue(rom, 0, 0x500);
            HardwareWorkHandle later = modules.queue(
                    rom, ABC_KOSM.length, 0x510);

            for (int frame = 0; frame < 32 && !modules.isReady(first); frame++) {
                modules.prepareQueuedModuleBeforeVSync();
                romFrameModuleStep(modules);
            }

            assertTrue(modules.isReady(first));
            assertFalse(modules.isReady(later));
            assertTrue(modules.modulesLeft(),
                    "Kos_modules_left remains nonzero for a later parent");

            while (modules.modulesLeft()) {
                modules.prepareQueuedModuleBeforeVSync();
                romFrameModuleStep(modules);
            }
            assertTrue(modules.isReady(later));
        }
    }

    @Test
    void submitsCanonicalArchiveSpanAndPublishesAfterPostObjectsCapture() throws Exception {
        Path romPath = tempDir.resolve("fixture.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);

            HardwareWorkHandle handle = queue.queue(rom, 0, 0x500);
            S3kKosModuleDescriptor descriptor = queue.descriptor(handle);

            assertEquals(ABC_KOSM.length, descriptor.compressedLength());
            assertEquals(3, descriptor.destinationLength());
            assertEquals(1, descriptor.moduleCount());
            assertEquals(0x500 * 32, descriptor.destinationAddress());
            assertFalse(queue.isReady(handle));

            for (int frame = 0; frame < 16 && !queue.isReady(handle); frame++) {
                queue.prepareQueuedModuleBeforeVSync();
                assertFalse(queue.isReady(handle),
                        "pre-VSync preparation must not publish readiness");
                romFrameModuleStep(queue);
            }

            assertTrue(queue.isReady(handle));
            assertFalse(queue.modulesLeft());
            assertArrayEquals(new byte[] {'A', 'B', 'C'}, queue.claim(handle));
        }
    }

    @Test
    void diagnosticsKeepModuleParentsSeparateFromDirectChildren()
            throws Exception {
        Path romPath = tempDir.resolve("diagnostics.gen");
        Files.write(romPath, TWO_MODULE_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct =
                    new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue modules =
                    new S3kKosModuleQueue(timing, direct);
            modules.queue(rom, 0, 0x500);
            romFrameModuleStep(modules);

            QueueDiagnosticSnapshot snapshot = modules.captureDiagnostics(
                    java.util.List.of());
            assertEquals(QueueDiagnosticSnapshot.Kind.S3K_KOS_MODULE,
                    snapshot.kind());
            assertEquals(-1, snapshot.activeSource());
            assertEquals(-1, snapshot.activeTotalWork());
            assertEquals(2, snapshot.activeRemainingWork());
            assertEquals(-1, snapshot.activeDestination());
            assertEquals(1, direct.physicalQueueSize(),
                    "active child belongs only to the direct queue");
            assertFalse(direct.captureDiagnostics(java.util.List.of()).prepared(),
                    "a KosM child queued by the module step is not armed until the direct FIFO is serviced");
        }
    }

    @Test
    void heldTailStillPublishesLaterChildOfActiveParent() throws Exception {
        Path romPath = tempDir.resolve("held-continuation.gen");
        Files.write(romPath, TWO_MODULE_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct =
                    new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue modules =
                    new S3kKosModuleQueue(timing, direct);
            modules.queue(rom, 0, 0x500);
            romFrameModuleStep(modules);
            HardwareWorkHandle firstChild =
                    preparation(timing.capture()).activeChild();

            while (!direct.isReady(firstChild)) {
                modules.prepareQueuedModuleBeforeVSync();
            }
            romFrameModuleStep(modules);
            assertEquals(1, preparation(timing.capture()).completedModules());
            assertNull(preparation(timing.capture()).activeChild());

            modules.deferChildSubmissionForHeldLoopTail();
            romFrameModuleStep(modules);

            assertNotNull(preparation(timing.capture()).activeChild(),
                    "a held boundary cannot re-defer an active parent's next module");
            assertEquals(1, direct.physicalQueueSize());
            assertFalse(direct.captureDiagnostics(List.of()).prepared());

            direct.deferNewHeadPreparationVisibilityForHeldLoopTail();
            direct.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);
            assertFalse(direct.captureDiagnostics(List.of()).prepared(),
                    "the held row publishes the child before its direct service is visible");
            direct.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);
            assertTrue(direct.captureDiagnostics(List.of()).prepared(),
                    "the held closure exposes the direct service");
        }
    }

    @Test
    void decodesTitleCardArchiveFromVerifiedRom() throws Exception {
        String configured = System.getProperty("s3k.rom.path");
        Assumptions.assumeTrue(configured != null && !configured.isBlank());
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(configured));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            HardwareWorkHandle handle = queue.queue(
                    rom,
                    Sonic3kConstants.ART_KOSM_TITLE_CARD_RED_ACT_ADDR,
                    Sonic3kConstants.VRAM_TITLE_CARD_BASE);
            S3kKosModuleDescriptor descriptor = queue.descriptor(handle);

            for (int frame = 0; frame < 512 && !queue.isReady(handle); frame++) {
                queue.prepareQueuedModuleBeforeVSync();
                romFrameModuleStep(queue);
            }

            assertTrue(queue.isReady(handle));
            byte[] archive = rom.readBytes(
                    descriptor.sourceAddress(),
                    descriptor.compressedLength());
            assertArrayEquals(
                    KosinskiReader.decompressModuled(archive, 0),
                    queue.claim(handle));
        }
    }

    @Test
    void aizIntroPlaneChildUsesRomKosDecompBufferIdentity() throws Exception {
        String configured = System.getProperty("s3k.rom.path");
        Assumptions.assumeTrue(configured != null && !configured.isBlank());
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(configured));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct =
                    new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);

            queue.queue(
                    rom,
                    Sonic3kConstants.ART_KOSM_AIZ_INTRO_PLANE_ADDR,
                    Sonic3kConstants.ARTTILE_AIZ_INTRO_PLANE);
            romFrameModuleStep(queue);

            var child = timing.capture().jobs().stream()
                    .filter(job -> job.kind()
                            == com.openggf.game.timing.HardwareWorkKind
                            .KOS_DECOMPRESSION_QUEUE)
                    .findFirst()
                    .orElseThrow();
            assertEquals(0x382626, child.romSourceAddress());
            assertEquals(1894, child.compressedLength());
            assertEquals(0xFFFFD000, child.destinationAddress());
            assertEquals(4096, child.destinationLength());
            assertEquals("kosinski", child.compressionVariant());
            assertEquals(1, child.moduleCount());
            assertEquals(
                    "sha256:c381a8f75b41d3e2d1e52fb90ae8a5c269b1daeb88dd198bd8fb3d07d3703a7b",
                    child.handle().submissionFingerprint());
        }
    }

    @Test
    void explicitMixedPolicyMapAllowsLiveChildrenBeforeRecordedParentAdmission()
            throws Exception {
        String configured = System.getProperty("s3k.rom.path");
        Assumptions.assumeTrue(configured != null && !configured.isBlank());
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(configured));
            HardwareTimingService timing = new HardwareTimingService();
            var recorded = timing.beginRecordedAdmission(java.util.Map.of(
                    HardwareWorkKind.KOS_MODULE_QUEUE,
                    HardwareReadinessAdmissionPolicy.RECORDED,
                    HardwareWorkKind.KOS_DECOMPRESSION_QUEUE,
                    HardwareReadinessAdmissionPolicy.LIVE,
                    HardwareWorkKind.NEMESIS_PLC_QUEUE,
                    HardwareReadinessAdmissionPolicy.LIVE));
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            HardwareWorkHandle handle = queue.queue(
                    rom,
                    Sonic3kConstants.ART_KOSM_HCZ2_SECONDARY_ADDR,
                    0x11B);

            assertEquals(5, queue.descriptor(handle).moduleCount(),
                    "the archive header pins five service modules");
            romFrameModuleStep(queue);
            for (int module = 1; module <= 5; module++) {
                S3kKosModuleSnapshot submitted = preparation(timing.capture());
                assertNotNull(submitted.activeChild());
                int preparations = 0;
                while (!direct.isReady(submitted.activeChild())) {
                    assertTrue(preparations++ < 4096,
                            "module " + module + "'s direct child must finish decompressing"
                                    + " within a bounded number of preparation steps");
                    queue.prepareQueuedModuleBeforeVSync();
                }
                S3kKosModuleSnapshot beforeRetirement = preparation(timing.capture());
                assertEquals(submitted.activeChild(), beforeRetirement.activeChild());
                assertEquals(module - 1, beforeRetirement.completedModules());
                assertFalse(queue.isReady(handle),
                        "preparation cannot admit recorded readiness");

                romFrameModuleStep(queue);
                assertEquals(module, preparation(timing.capture()).completedModules());
                if (module < 5) {
                    romFrameModuleStep(queue);
                }
            }

            HardwareTimingSnapshot preparedAtFrameFive = timing.capture();
            assertNotNull(preparedAtFrameFive.jobs().getFirst().preparedPayload(),
                    "all five modules must be prepared well before frame 131");
            assertFalse(queue.isReady(handle),
                    "RECORDED mode holds prepared work until its trace edge");

            for (int frame = 6; frame <= 131; frame++) {
                queue.prepareQueuedModuleBeforeVSync();
                romFrameModuleStep(queue);
                assertFalse(queue.isReady(handle),
                        "service cadence cannot admit readiness before the trace edge");
            }
            recorded.admitRecordedCompletion(
                    HardwareServiceBoundary.POST_OBJECTS,
                    handle.kind(),
                    handle.ordinal(),
                    handle.submissionFingerprint());
            assertTrue(queue.isReady(handle));
        }
    }

    @Test
    void stepRetiresOneChildBeforeFollowingStepSubmitsNextModule() throws Exception {
        Path romPath = tempDir.resolve("two-modules.gen");
        Files.write(romPath, TWO_MODULE_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            HardwareWorkHandle parent = queue.queue(rom, 0, 0x500);

            romFrameModuleStep(queue);
            S3kKosModuleSnapshot submittedFirst = preparation(timing.capture());
            assertEquals(0, submittedFirst.completedModules());
            assertNotNull(submittedFirst.activeChild());
            assertEquals(1, direct.physicalQueueSize());

            int firstPreparations = 0;
            while (!direct.isReady(submittedFirst.activeChild())) {
                assertTrue(firstPreparations++ < 4096,
                        "the first module's direct child must finish decompressing"
                                + " within a bounded number of preparation steps");
                queue.prepareQueuedModuleBeforeVSync();
            }
            romFrameModuleStep(queue);
            S3kKosModuleSnapshot retiredFirst = preparation(timing.capture());
            assertEquals(1, retiredFirst.completedModules());
            assertEquals(null, retiredFirst.activeChild());
            assertEquals(0, direct.physicalQueueSize());
            assertFalse(queue.isReady(parent));

            romFrameModuleStep(queue);
            S3kKosModuleSnapshot submittedSecond = preparation(timing.capture());
            assertNotNull(submittedSecond.activeChild());
            assertEquals(1, submittedSecond.completedModules());
            assertEquals(1, direct.physicalQueueSize());
        }
    }

    @Test
    void fullDirectFifoDefersModuleChildWithoutThrowing() throws Exception {
        Path romPath = tempDir.resolve("full-direct.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            for (int index = 0; index < 4; index++) {
                direct.queueStandardKos(
                        rom, 2, S3kKosRamDestinations.blockTableOffset(index));
            }
            queue.queue(rom, 0, 0x500);

            romFrameModuleStep(queue);

            assertEquals(4, direct.physicalQueueSize());
            assertEquals(null, preparation(timing.capture()).activeChild());
        }
    }

    @Test
    void interruptedChildRequiresCompletedDecodeAndAnOtherwiseEmptyFifo() throws Exception {
        Path romPath = tempDir.resolve("interrupted-kosm.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            var port = new HardwareTimingReplayPort(timing.beginRecordedAdmission());
            var observer = new TraceHardwareTimingBoundaryObserver(port);
            var direct = new S3kKosDecompressionQueue(timing);
            var queue = new S3kKosModuleQueue(timing, direct);
            var parent = queue.queue(rom, 0, 0x500);
            romFrameModuleStep(queue);
            var child = preparation(timing.capture()).activeChild();
            assertNotNull(child);
            port.install(new HardwareTimingSchedule(List.of(
                    new HardwareCompletionEdge(1, HardwareServiceBoundary.POST_OBJECTS,
                            parent.kind(), parent.ordinal(), parent.submissionFingerprint()),
                    new HardwareCompletionEdge(1, HardwareServiceBoundary.PRE_MAIN_LOOP,
                            child.kind(), child.ordinal(), child.submissionFingerprint()))));
            var beforeService = timing.capture();
            var beforeObserver = port.capture();
            observer.beginRawFrame(1);
            timing.service(HardwareServiceBoundary.VINT_SERVICE);
            observer.onBoundary(HardwareServiceBoundary.VINT_SERVICE);
            queue.finishInterruptedDecompression(observer);
            assertFalse(direct.isReady(child), "the edge cannot prepare a new child");

            timing.restore(beforeService);
            port.restore(beforeObserver);
            queue.prepareQueuedModuleBeforeVSync();
            observer.beginRawFrame(1);
            timing.service(HardwareServiceBoundary.VINT_SERVICE);
            observer.onBoundary(HardwareServiceBoundary.VINT_SERVICE);
            var beforeTail = timing.capture();
            var beforeFifo = direct.capture();
            direct.queueStandardKos(rom, 2, S3kKosRamDestinations.BLOCK_TABLE);
            queue.finishInterruptedDecompression(observer);
            assertFalse(direct.isReady(child), "a later direct entry still prevents the claim");
            assertEquals(2, direct.physicalQueueSize());

            timing.restore(beforeTail);
            direct.restore(beforeFifo);
            queue.finishInterruptedDecompression(observer);
            assertTrue(direct.isReady(child));
            assertEquals(0, direct.physicalQueueSize());
            assertFalse(queue.isReady(parent), "the ordinary module step still owns the claim");
            queue.processModuleQueueAfterObjects();
            observer.onBoundary(HardwareServiceBoundary.POST_OBJECTS);
            assertArrayEquals(new byte[] {'A', 'B', 'C'}, queue.claim(parent));
            port.verifySegmentEdges();
        }
    }

    @Test
    void ordinaryTailDelaysChildClaimUntilCompleteDirectFifoIsEmpty()
            throws Exception {
        Path romPath = tempDir.resolve("ordinary-tail.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            HardwareWorkHandle parent = queue.queue(rom, 0, 0x500);
            romFrameModuleStep(queue);
            HardwareWorkHandle child = preparation(timing.capture()).activeChild();
            HardwareWorkHandle ordinary = direct.queueStandardKos(
                    rom, 2, S3kKosRamDestinations.BLOCK_TABLE);

            int childPreparations = 0;
            while (!direct.isReady(child)) {
                assertTrue(childPreparations++ < 4096,
                        "the module child must finish decompressing within a bounded"
                                + " number of preparation steps");
                queue.prepareQueuedModuleBeforeVSync();
            }
            romFrameModuleStep(queue);
            assertEquals(0, preparation(timing.capture()).completedModules());
            assertFalse(queue.isReady(parent));

            int ordinaryPreparations = 0;
            while (!direct.isReady(ordinary)) {
                assertTrue(ordinaryPreparations++ < 4096,
                        "the ordinary direct entry behind the module child must finish"
                                + " decompressing within a bounded number of preparation steps");
                queue.prepareQueuedModuleBeforeVSync();
            }
            romFrameModuleStep(queue);

            assertTrue(queue.isReady(parent));
            assertEquals(1, timing.capture().jobs().stream()
                    .filter(job -> job.kind()
                            == com.openggf.game.timing.HardwareWorkKind.KOS_MODULE_QUEUE)
                    .count());
            assertEquals(2, timing.capture().jobs().stream()
                    .filter(job -> job.kind()
                            == com.openggf.game.timing.HardwareWorkKind.KOS_DECOMPRESSION_QUEUE)
                    .count());
        }
    }

    @Test
    void zeroModuleParentCanOnlyPrepareAtItsModuleStep() throws Exception {
        Path romPath = tempDir.resolve("empty-kosm.gen");
        Files.write(romPath, EMPTY_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            HardwareWorkHandle parent = queue.queue(rom, 0, 0x500);

            timing.service(HardwareServiceBoundary.PRE_MAIN_LOOP);
            direct.afterTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);
            assertNull(timing.capture().jobs().getFirst().preparedPayload());
            assertFalse(queue.isReady(parent));

            timing.service(HardwareServiceBoundary.VINT_SERVICE);
            assertNull(timing.capture().jobs().getFirst().preparedPayload());
            assertFalse(queue.isReady(parent));

            romFrameModuleStep(queue);
            assertTrue(queue.isReady(parent));
            assertArrayEquals(new byte[0], queue.claim(parent));
        }
    }

    @Test
    void preparedButNotYetAdmittedParentsDoNotOccupyPhysicalFifoCapacity()
            throws Exception {
        Path romPath = tempDir.resolve("recorded-empty-kosm.gen");
        Files.write(romPath, EMPTY_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            timing.beginRecordedAdmission();
            S3kKosDecompressionQueue direct =
                    new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue =
                    new S3kKosModuleQueue(timing, direct);

            for (int index = 0; index < 4; index++) {
                HardwareWorkHandle parent =
                        queue.queue(rom, 0, 0x500 + index);
                romFrameModuleStep(queue);
                assertFalse(queue.isReady(parent),
                        "recorded admission must retain prepared results");
                assertNotNull(timing.capture().jobs().get(index)
                                .preparedPayload(),
                        "the parent must have left the physical FIFO");
            }

            assertNotNull(queue.queue(rom, 0, 0x504));
        }
    }

    @Test
    void rejectsDirectOwnerFromAnotherTimingLedger() {
        HardwareTimingService parentTiming = new HardwareTimingService();
        HardwareTimingService directTiming = new HardwareTimingService();
        S3kKosDecompressionQueue direct =
                new S3kKosDecompressionQueue(directTiming);

        assertThrows(IllegalArgumentException.class,
                () -> new S3kKosModuleQueue(parentTiming, direct));
    }

    @Test
    void ordinaryHeadWorkDelaysChildAndParentUntilLaterPost() throws Exception {
        Path romPath = tempDir.resolve("ordinary-head.gen");
        Files.write(romPath, ABC_KOSM);
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            HardwareTimingService timing = new HardwareTimingService();
            S3kKosDecompressionQueue direct = new S3kKosDecompressionQueue(timing);
            S3kKosModuleQueue queue = new S3kKosModuleQueue(timing, direct);
            for (int index = 0; index < 4; index++) {
                direct.queueStandardKos(
                        rom, 2, S3kKosRamDestinations.blockTableOffset(index));
            }
            HardwareWorkHandle parent = queue.queue(rom, 0, 0x500);

            romFrameModuleStep(queue);
            assertNull(preparation(timing.capture()).activeChild());

            while (direct.physicalQueueSize() == 4) {
                queue.prepareQueuedModuleBeforeVSync();
            }
            romFrameModuleStep(queue);
            HardwareWorkHandle child =
                    preparation(timing.capture()).activeChild();
            assertNotNull(child);
            assertEquals(4, direct.physicalQueueSize(),
                    "the module child must join behind three ordinary entries");

            int queuedChildPreparations = 0;
            while (!direct.isReady(child)) {
                assertTrue(queuedChildPreparations++ < 4096,
                        "the module child queued behind three ordinary entries must finish"
                                + " decompressing within a bounded number of preparation steps");
                queue.prepareQueuedModuleBeforeVSync();
                if (!direct.isReady(child)) {
                    romFrameModuleStep(queue);
                    assertEquals(0,
                            preparation(timing.capture()).completedModules());
                    assertFalse(queue.isReady(parent));
                }
            }
            assertFalse(direct.decompressionsPending());
            assertEquals(0, preparation(timing.capture()).completedModules());
            assertFalse(queue.isReady(parent),
                    "PRE retirement cannot advance the module parent");

            romFrameModuleStep(queue);
            assertTrue(queue.isReady(parent),
                    "the following POST owns the one parent transition");
        }
    }

    /**
     * Drives one ROM module-queue transition: the {@code
     * Process_Kos_Module_Queue} state step the previous {@code LevelLoop}
     * iteration left in its tail (sonic3k.asm:7940), then the {@code
     * POST_OBJECTS} readiness capture. The direct FIFO is deliberately not
     * serviced in between, so a just-submitted child stays observable.
     */
    private static void romFrameModuleStep(S3kKosModuleQueue queue) {
        queue.beforeTimingService(HardwareServiceBoundary.PRE_MAIN_LOOP);
        queue.processModuleQueueAfterObjects();
    }

    private static S3kKosModuleSnapshot preparation(HardwareTimingSnapshot snapshot) {
        return (S3kKosModuleSnapshot) snapshot.jobs().stream()
                .filter(job -> job.kind()
                        == com.openggf.game.timing.HardwareWorkKind.KOS_MODULE_QUEUE)
                .findFirst()
                .orElseThrow()
                .preparationSnapshot();
    }
}
