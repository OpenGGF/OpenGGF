package com.openggf.game.sonic3k.resources;

import com.openggf.data.Rom;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.resources.QueueDiagnosticSnapshot;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareTimingBoundaryObserver;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.timing.HardwareWorkHandle;
import com.openggf.level.objects.ObjectServices;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.function.BooleanSupplier;

/** S3K-owned facade for the direct Kosinski FIFO and KosM parent queue. */
public final class S3kRuntimeArtCoordinator implements RuntimeArtCoordinator,
        com.openggf.game.internal.PatternModuleQueueOwner,
        com.openggf.game.internal.FrontendPatternHandoffOwner,
        com.openggf.game.internal.PlayerDplcDmaSink,
        RewindSnapshottable<S3kRuntimeArtCoordinator.Snapshot> {
    public static final String REWIND_KEY = "s3k-runtime-art-coordinator";

    private static final Logger LOG =
            Logger.getLogger(S3kRuntimeArtCoordinator.class.getName());

    private final S3kKosDecompressionQueue directQueue;
    private final S3kKosModuleQueue moduleQueue;
    private final BooleanSupplier objectEntryArtReady;
    private final S3kPatternModuleTransfer patternTransfer = new S3kPatternModuleTransfer();
    private final S3kFrontendPatternResidency frontendPatterns = new S3kFrontendPatternResidency();
    private final com.openggf.game.sonic3k.timing.S3kVIntDmaLedger vintDmaLedger =
            new com.openggf.game.sonic3k.timing.S3kVIntDmaLedger();
    public S3kFrontendPatternResidency frontendPatternResidency(){return frontendPatterns;}
    @Override public String frontendPatternFormat(){return "genesis-native-patterns-v1";}
    @Override public byte[] captureFrontendPatterns(){return frontendPatterns.handoff();}
    @Override public void acceptFrontendPatterns(byte[] packed){frontendPatterns.inherit(packed);}
    @Override public void retireFrontendPatterns(){frontendPatterns.retire();}
    private FreshLevelRuntimeArtRequest deferredFreshLevelRuntimeArt;
    private boolean deferredFreshLevelPublicationBlockedReported;

    private record FreshLevelRuntimeArtRequest(
            Rom rom, int primarySource, int secondarySource) {
    }

    public record Snapshot(
            Rom deferredRom,
            int deferredPrimarySource,
            int deferredSecondarySource,
            List<HardwareWorkHandle> freshLevelHandoffHandles) {
        public Snapshot {
            freshLevelHandoffHandles = List.copyOf(freshLevelHandoffHandles);
        }
    }

    public S3kRuntimeArtCoordinator(HardwareTimingService timing) {
        this(timing, () -> true);
    }

    public S3kRuntimeArtCoordinator(HardwareTimingService timing, BooleanSupplier objectEntryArtReady) {
        this.objectEntryArtReady = Objects.requireNonNull(objectEntryArtReady, "objectEntryArtReady");
        directQueue = new S3kKosDecompressionQueue(
                Objects.requireNonNull(timing, "timing"));
        moduleQueue = new S3kKosModuleQueue(timing, directQueue);
        moduleQueue.bindModuleTransferObserver(patternTransfer);
    }

    @Override
    public boolean levelEntryArtReady() {
        // Physical FIFO capacity alone excludes prepared-but-unadmitted parents.
        // A ready fresh-level result also needs its native consumer's handoff.
        return deferredFreshLevelRuntimeArt == null
                && !moduleQueue.hasPendingPhysicalModules()
                && !moduleQueue.modulesLeft()
                && !directQueue.decompressionsPending()
                && !moduleQueue.hasFreshLevelHandoffs()
                && objectEntryArtReady.getAsBoolean();
    }

    public static S3kRuntimeArtCoordinator from(
            RuntimeArtCoordinator coordinator) {
        if (coordinator instanceof S3kRuntimeArtCoordinator s3k) {
            return s3k;
        }
        throw new IllegalStateException(
                "S3K runtime art requires the S3K game-owned coordinator");
    }

    public static S3kRuntimeArtCoordinator current() {
        return from(GameServices.runtimeArtCoordinator());
    }

    public static S3kRuntimeArtCoordinator from(ObjectServices services) {
        return from(services.runtimeArtCoordinator());
    }

    @Override public void bindPatternModuleQueue(com.openggf.level.resources.KosinskiModuleQueue queue) {
        patternTransfer.attach(queue);
    }

    /** Pairs an admitted physical entry with its actual already-submitted ROM job. */
    public static HardwareWorkHandle bindPatternModule(ObjectServices services, HardwareWorkHandle handle) {
        var physical = services.kosinskiModuleQueue();
        if (physical != null) {
            from(services).bindAdmittedPatternModule(physical, handle);
        }
        return handle;
    }

    void bindAdmittedPatternModule(com.openggf.level.resources.KosinskiModuleQueue physical,
            HardwareWorkHandle handle) {
        patternTransfer.bind(physical, handle, moduleQueue.descriptor(handle));
    }

    /** Explicit binding when the producer retained its submitted ordinal before physical enqueue. */
    public static void bindPatternModule(ObjectServices services, long ordinal) {
        if (ordinal < 0) return; // Explicit bare object fixture without runtime timing.
        var handle = services.hardwareTiming().pendingHandle(
                com.openggf.game.timing.HardwareWorkKind.KOS_MODULE_QUEUE, ordinal).orElseThrow();
        bindPatternModule(services, handle);
    }

    /** A native physical producer whose global queue has no sprite-owned claim handle. */
    public static boolean queueGlobalPatternModule(ObjectServices services, int source, int destinationVramBytes)
            throws java.io.IOException {
        return queueGlobalPatternModule(services, source, destinationVramBytes, false);
    }

    /** Entry art submitted by the initial object pass can finish in the destination LevelLoop. */
    public static boolean queueLevelEntryPatternModule(ObjectServices services, int source, int destinationVramBytes)
            throws java.io.IOException {
        return queueGlobalPatternModule(services, source, destinationVramBytes,
                com.openggf.level.objects.ObjectManagerInternalAccess.isInitialObjectDispatchActive(
                        services.objectManager()));
    }

    private static boolean queueGlobalPatternModule(ObjectServices services, int source, int destinationVramBytes,
                                                    boolean exportableAcrossSegment) throws java.io.IOException {
        var physical = services.kosinskiModuleQueue();
        if (physical == null) throw new IllegalStateException("Native global module has no physical queue");
        S3kRuntimeArtCoordinator owner;
        try {
            owner = from(services);
        } catch (IllegalStateException unavailable) {
            if (!"runtime-art coordination is unavailable in these object services".equals(unavailable.getMessage()))
                throw unavailable;
            return physical.enqueue(services.rom(), source, destinationVramBytes);
        }
        var handle = owner.queuePairedPatternModule(services, source, destinationVramBytes, exportableAcrossSegment);
        if (handle == null) return false;
        owner.patternTransfer.claimAutomatically(handle);
        return true;
    }

    /**
     * Native physical request whose provider retains and claims the returned handle.
     * Null means either native FIFO is full; no request was admitted. Unlike a
     * global producer, this path never installs a second, automatic claim owner.
     */
    public static HardwareWorkHandle queueRetainedPatternModule(ObjectServices services,
            int source, int destinationVramBytes) throws java.io.IOException {
        return from(services).queuePairedPatternModule(services, source, destinationVramBytes, false);
    }

    private HardwareWorkHandle queuePairedPatternModule(ObjectServices services,
            int source, int destinationVramBytes, boolean exportableAcrossSegment) throws java.io.IOException {
        var physical = Objects.requireNonNull(services.kosinskiModuleQueue(),
                "Native module has no physical queue");
        if (destinationVramBytes < 0 || destinationVramBytes > 0xFFE0
                || (destinationVramBytes & 31) != 0) {
            throw new IllegalArgumentException("Native module destination must be a VRAM tile");
        }
        // Both facades represent the same four-entry native FIFO. Reject before
        // either mutation, including timing-only predecessors with no journal.
        if (!moduleQueue.hasCapacity() || physical.queuedArchiveCount()
                == com.openggf.level.resources.KosinskiModuleQueue.CAPACITY) return null;
        // ROM inspection is preparation, not physical header initialization.
        // Its I/O/shape failures must precede physical enqueue. Later physical
        // entries still retain raw source/destination until their native shift.
        var prepared = moduleQueue.prepareSubmission(
                services.rom(), source, destinationVramBytes / 32, exportableAcrossSegment);
        patternTransfer.attach(physical); // Reject a different session owner before enqueue.
        com.openggf.game.sonic3k.Sonic3kPlcLoader.bindRuntimePatternDmaTarget(physical, services);
        // Physical header/ROM checks precede the actual logical submission;
        // even its ordinal-exhaustion guard cannot strand a physical entry.
        var handle = com.openggf.level.resources.KosModuleTransferAccess.enqueuePaired(
                physical, services.rom(), source, destinationVramBytes,
                () -> moduleQueue.submitPrepared(prepared));
        if (handle == null) return null;
        patternTransfer.bind(physical, handle, prepared.descriptor());
        return handle;
    }

    /** Existing VInt DMA service is the only ordinary publication authority. */
    public void publishPatternModuleDma() { patternTransfer.publish(); }

    /** {@code Tails_Tail_Load_PLC} submissions go to the V-int DMA record. */
    @Override
    public void tailsTailLoadPlc(int mappingFrame, com.openggf.level.render.SpriteDplcFrame dplc) {
        vintDmaLedger.observeTailsTailFrame(mappingFrame, dplc);
    }

    /**
     * {@code Sonic_Load_PLC} and {@code Knuckles_Load_PLC} share {@code Player_prev_frame} and ArtTile_Player_1;
     * {@code Tails_Load_PLC} uses {@code Player_prev_frame_P2} and ArtTile_Player_2 whatever Tails' player slot.
     */
    @Override
    public void playerLoadPlc(com.openggf.sprites.playable.AbstractPlayableSprite player, int mappingFrame,
                              com.openggf.level.render.SpriteDplcFrame dplc) {
        var slot = bodySlot(player);
        if (!nativeBodyProducer(player)) {
            // Donor art or the slot stage's engine player: its DPLC cues are not the ROM routine's.
            vintDmaLedger.markPlayerFrameUnobserved(slot);
            return;
        }
        vintDmaLedger.observePlayerFrame(slot, mappingFrame, dplc);
    }

    @Override
    public void playerLoadPlcOwnedByObject(com.openggf.sprites.playable.AbstractPlayableSprite player) {
        vintDmaLedger.markPlayerFrameUnobserved(bodySlot(player));
    }

    private static com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.BodySlot bodySlot(
            com.openggf.sprites.playable.AbstractPlayableSprite player) {
        return player instanceof com.openggf.sprites.playable.Tails
                ? com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.BodySlot.TAILS
                : com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.BodySlot.SONIC_KNUCKLES;
    }

    /**
     * Native {@code *_Load_PLC} statements need the ROM's own player art and the level's own player object. A
     * cross-game donor draws with donor DPLC tables, and the slot stage's ROM player is the dedicated
     * {@code Obj_Sonic_RotatingSlotBonus} that this engine replaces with the ordinary player.
     */
    private static boolean nativeBodyProducer(com.openggf.sprites.playable.AbstractPlayableSprite player) {
        if (CrossGameFeatureInternalAccess.donatedArt(player)) {
            return false;
        }
        return !(GameServices.module() != null
                && GameServices.module().getBonusStageProvider() instanceof com.openggf.game.sonic3k.Sonic3kBonusStageCoordinator bonus
                && bonus.activeSlotRuntime() != null);
    }

    /** Per-V-int DMA work record (diagnostic budget term; never an activation input). */
    public com.openggf.game.sonic3k.timing.S3kVIntDmaLedger vintDmaLedger() { return vintDmaLedger; }

    /** KosM completions the next drain will DMA, as Add_To_DMA_Queue entries. */
    public List<com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.QueuedEntry> pendingKosModuleDmaEntries() {
        var entries = new java.util.ArrayList<com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.QueuedEntry>();
        for (var write : patternTransfer.pendingDmaWrites()) {
            entries.add(new com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.QueuedEntry(
                    com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.Producer.KOS_MODULE,
                    write.data().length / 2, write.destinationVramBytes()));
        }
        return entries;
    }

    public S3kKosDecompressionQueue directQueue() {
        return directQueue;
    }

    public S3kKosModuleQueue moduleQueue() {
        return moduleQueue;
    }

    @Override
    public void finishInterruptedDecompression(HardwareTimingBoundaryObserver observer) {
        moduleQueue.finishInterruptedDecompression(observer);
    }

    /**
     * Defers a fresh-level terrain submission until the current loop tail has
     * serviced PRE_MAIN_LOOP.
     *
     * <p>Used only when the caller is still ahead of the ROM's
     * {@code Kos_modules_left} gate; see
     * {@link #freshLevelArtWaitsForModuleQueue}. Once that gate is clear,
     * {@code LoadLevelLoadBlock} queues both parents at the call and only then
     * blocks (docs/skdisasm/sonic3k.asm:9763, 9770, 9772-9779), so deferring
     * there would invert the ROM's order against everything that queues later:
     * the deferred batch releases its slots and the following frames' object
     * art takes them, starving the terrain art behind a full FIFO.
     */
    public void deferFreshLevelRuntimeArt(
            Rom rom, int primarySource, int secondarySource) {
        // A newer fresh load supersedes a handoff that has not yet reached the
        // publication tail. No production work for the older request exists.
        deferredFreshLevelRuntimeArt = new FreshLevelRuntimeArtRequest(
                Objects.requireNonNull(rom, "rom"), primarySource, secondarySource);
        deferredFreshLevelPublicationBlockedReported = false;
    }

    /**
     * Publishes a fresh-level KosM batch before the first post-title loop row.
     * The ROM's {@code LoadLevelLoadBlock} call queues the parent before the
     * held transition boundary; the first child is then exposed by the next
     * loop's VBlank services.
     */
    /**
     * Whether the module queue is still draining a previous producer's
     * parents, which is the ROM's own precondition for reaching
     * {@code LoadLevelLoadBlock} at all.
     *
     * <p>{@code Obj_TitleCardCreate} holds the card's routine on
     * {@code tst.b (Kos_modules_left).w} (docs/skdisasm/sonic3k.asm:62209-62211)
     * until the archives {@code Obj_TitleCardInit} queued have finished, and
     * only then does the locked loop release and {@code Level:} run
     * {@code LoadLevelLoadBlock} (:7793). So a caller arriving while modules
     * are still outstanding is ahead of the ROM's control flow, not short of
     * FIFO capacity.
     */
    public boolean freshLevelArtWaitsForModuleQueue() {
        return moduleQueue.hasPendingPhysicalModules();
    }

    public void submitFreshLevelRuntimeArt(
            Rom rom, int primarySource, int secondarySource) {
        Objects.requireNonNull(rom, "rom");
        List<Integer> sources = new ArrayList<>();
        sources.add(primarySource);
        if (secondarySource != primarySource && secondarySource > 0) {
            sources.add(secondarySource);
        }
        if (!moduleQueue.hasCapacityFor(sources.size())) {
            throw new IllegalStateException(
                    "S3K fresh-level KosM batch cannot fit in the module FIFO");
        }
        try {
            List<HardwareWorkHandle> handles =
                    moduleQueue.queueSequentialBatch(rom, sources, 0);
            for (HardwareWorkHandle handle : handles) {
                moduleQueue.claimAfterFreshLevelHandoff(handle);
            }
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(
                    "Unable to submit fresh-level runtime art", exception);
        }
    }

    /**
     * ROM {@code LevelLoop} runs {@code Process_Kos_Module_Queue} in the loop
     * tail (sonic3k.asm:7940) and {@code Process_Kos_Queue} (7887) directly
     * after it, still ahead of {@code Wait_VSync} (7888) and the
     * {@code Level_frame_counter} increment (7889). Both are tail work for the
     * frame whose objects just ran, so the module step lands at
     * {@code POST_OBJECTS} and the direct FIFO service at {@code PRE_MAIN_LOOP},
     * in that order, at the end of the same frame.
     */
    @Override
    public void beforeTimingService(HardwareServiceBoundary boundary) {
        moduleQueue.beforeTimingService(boundary);
    }

    @Override
    public void afterTimingService(HardwareServiceBoundary boundary) {
        directQueue.afterTimingService(boundary);
        moduleQueue.afterTimingService(boundary);
        if (boundary == HardwareServiceBoundary.PRE_MAIN_LOOP) {
            moduleQueue.stepDeferredChildAfterDirectTail();
        }
        moduleQueue.claimReadyFreshLevelHandoffs();
        patternTransfer.claimReady(moduleQueue);
        if (boundary == HardwareServiceBoundary.PRE_MAIN_LOOP
                && deferredFreshLevelRuntimeArt != null) {
            FreshLevelRuntimeArtRequest request = deferredFreshLevelRuntimeArt;
            List<Integer> sources = new ArrayList<>();
            sources.add(request.primarySource());
            if (request.secondarySource() != request.primarySource()
                    && request.secondarySource() > 0) {
                sources.add(request.secondarySource());
            }
            if (!moduleQueue.hasCapacityFor(sources.size())) {
                // The retry is per-service and silent by design: the ROM's own
                // producer simply finds no free slot this frame and comes back.
                // A queue that never drains turns that into an unbounded silent
                // stall, though, and the request is then never published at all.
                // Say so once per request rather than once per attempt.
                if (!deferredFreshLevelPublicationBlockedReported) {
                    deferredFreshLevelPublicationBlockedReported = true;
                    LOG.warning(String.format(
                            "S3K fresh-level KosM batch cannot publish: needs %d"
                                    + " slots, module FIFO holds %d of %d"
                                    + " (primary source 0x%X). Retrying every"
                                    + " service; this is silent from here on.",
                            sources.size(),
                            moduleQueue.physicalQueueSize(),
                            S3kKosModuleQueue.MAX_QUEUE_DEPTH,
                            request.primarySource()));
                }
                return;
            }
            try {
                List<HardwareWorkHandle> handles =
                        moduleQueue.queueSequentialBatch(request.rom(), sources, 0);
                for (HardwareWorkHandle handle : handles) {
                    moduleQueue.claimAfterFreshLevelHandoff(handle);
                }
                deferredFreshLevelRuntimeArt = null;
                deferredFreshLevelPublicationBlockedReported = false;
            } catch (java.io.IOException exception) {
                throw new IllegalStateException(
                        "Unable to publish deferred fresh-level runtime art", exception);
            }
        }
    }

    @Override
    public void deferProductionSubmissionForHeldLoopTail() {
        moduleQueue.deferChildSubmissionForHeldLoopTail();
        directQueue.deferNewHeadPreparationVisibilityForHeldLoopTail();
    }

    @Override
    public void deferProductionFirstChildForLateProducer() {
        moduleQueue.deferFirstChildForLateProducer();
        directQueue.deferNewHeadPreparationVisibilityForHeldLoopTail();
    }

    @Override
    public void deferProductionSubmissionForHeldLoopTailClosure() {
        moduleQueue.deferChildSubmissionForHeldLoopTailClosure();
    }

    @Override
    public void finishHeldLoopTailClosure() {
        moduleQueue.finishHeldLoopTailClosure();
    }

    @Override
    public boolean ownsHeldLevelCounterHardwareTail() {
        return true;
    }

    @Override
    public String key() {
        return REWIND_KEY;
    }

    @Override
    public Snapshot capture() {
        FreshLevelRuntimeArtRequest request = deferredFreshLevelRuntimeArt;
        return new Snapshot(
                request == null ? null : request.rom(),
                request == null ? -1 : request.primarySource(),
                request == null ? -1 : request.secondarySource(),
                moduleQueue.captureFreshLevelHandoffHandles());
    }

    @Override
    public void restore(Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        moduleQueue.restoreFreshLevelHandoffHandles(
                snapshot.freshLevelHandoffHandles());
        if (snapshot.deferredPrimarySource() < 0) {
            if (snapshot.deferredRom() != null
                    || snapshot.deferredSecondarySource() >= 0) {
                throw new IllegalStateException(
                        "invalid empty fresh-level runtime-art snapshot");
            }
            deferredFreshLevelRuntimeArt = null;
            deferredFreshLevelPublicationBlockedReported = false;
            return;
        }
        if (snapshot.deferredRom() == null
                || snapshot.deferredSecondarySource() < 0) {
            throw new IllegalStateException(
                    "invalid deferred fresh-level runtime-art snapshot");
        }
        deferredFreshLevelRuntimeArt = new FreshLevelRuntimeArtRequest(
                snapshot.deferredRom(), snapshot.deferredPrimarySource(),
                snapshot.deferredSecondarySource());
        deferredFreshLevelPublicationBlockedReported = false;
    }

    @Override
    public List<QueueDiagnosticSnapshot> captureQueueDiagnostics() {
        return List.of(
                directQueue.captureDiagnostics(List.of()),
                moduleQueue.captureDiagnostics(List.of()));
    }

    @Override
    public void registerRewindAdapters(RewindRegistry registry) {
        registry.register(directQueue);
        registry.register(this);
        registry.register(patternTransfer);
        registry.register(frontendPatterns);
        registry.register(vintDmaLedger);
    }

    @Override
    public void deregisterRewindAdapters(RewindRegistry registry) {
        registry.deregister(REWIND_KEY);
        registry.deregister(S3kPatternModuleTransfer.REWIND_KEY);
        registry.deregister(com.openggf.game.sonic3k.timing.S3kVIntDmaLedger.REWIND_KEY);
        registry.deregister(S3kFrontendPatternResidency.KEY);
        registry.deregister(S3kKosDecompressionQueue.REWIND_KEY);
    }

    /** Discard pending Kosinski work without disturbing frontend patterns or timing authority. */
    public void clearForLevelEntry() {
        directQueue.timingOwner().discardPendingKosinskiWork();
        patternTransfer.clearForLevelEntry();
        resetKosQueues();
    }

    @Override
    public void resetForMissingSnapshot() {
        patternTransfer.clear();
        vintDmaLedger.clear();
        frontendPatterns.resetForMissingSnapshot();
        resetKosQueues();
    }

    private void resetKosQueues() {
        directQueue.resetForMissingSnapshot();
        moduleQueue.resetForMissingSnapshot();
        deferredFreshLevelRuntimeArt = null;
        deferredFreshLevelPublicationBlockedReported = false;
    }
}
