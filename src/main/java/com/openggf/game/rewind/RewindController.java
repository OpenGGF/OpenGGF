package com.openggf.game.rewind;

import com.openggf.audio.AudioManager;
import com.openggf.audio.rewind.AudioKeyframeStore;
import com.openggf.audio.rewind.AudioLogicalSnapshot;
import com.openggf.audio.rewind.AudioPresentationPolicy;
import com.openggf.audio.rewind.AudioReplayReason;
import com.openggf.audio.rewind.AudioReplayScope;
import com.openggf.audio.rewind.AudioTimelineInternalAccess;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.SectionProfiler;
import com.openggf.graphics.FadeManagerSnapshot;

import java.util.Objects;
import java.util.logging.Logger;

public final class RewindController {

    private static final Logger LOGGER = Logger.getLogger(RewindController.class.getName());
    private static final String FADE_MANAGER_KEY = "fademanager";

    private final RewindRegistry registry;
    private final KeyframeStore keyframes;
    private final InputSource inputs;
    private final EngineStepper engineStepper;
    private final SegmentCache segmentCache;
    private final int keyframeInterval;
    private int gameplayCheckpointInterval;
    private final AudioManager audioManager;
    private final AudioKeyframeStore audioKeyframes;
    // GameLoop owns a monotonic audio clock across title/fade/load ticks. Its
    // externally recorded gameplay frames have a separate, resettable origin.
    private final java.util.NavigableMap<Integer, Long> audioTimelineFrames = new java.util.TreeMap<>();
    private final SectionProfiler profiler;

    private int currentFrame;
    private boolean audioRestoreDeferred;
    private int replayDepth;
    private RewindDeterminismAuditor determinismAuditor;
    private java.util.function.BooleanSupplier replayAdmission = () -> true;
    private int historyOperationDepth;
    private CompositeSnapshot hardwareClaimFloor;
    private int lastCapturedKeyframeFrame = -1;
    private CompositeSnapshot lastCapturedKeyframeSnapshot;
    private int pendingStepBackwardLimit = 1;
    private java.util.function.BooleanSupplier pendingStepBackwardStopCondition;

    /** Optional lifetime admission for an installed live history. Generic history edits remain independent. */
    public void setReplayAdmission(java.util.function.BooleanSupplier admission) {
        replayAdmission = Objects.requireNonNull(admission, "admission");
    }

    /** Boundary reporters must wait until snapshot application/auditing has completed. */
    public boolean isApplyingHistory() {
        return historyOperationDepth != 0;
    }


    public RewindController(
            RewindRegistry registry,
            KeyframeStore keyframes,
            InputSource inputs,
            EngineStepper engineStepper,
            int keyframeInterval) {
        this(registry, keyframes, inputs, engineStepper, keyframeInterval, null, null);
    }

    public RewindController(
            RewindRegistry registry,
            KeyframeStore keyframes,
            InputSource inputs,
            EngineStepper engineStepper,
            int keyframeInterval,
            AudioManager audioManager) {
        this(registry, keyframes, inputs, engineStepper, keyframeInterval, audioManager, null);
    }

    public RewindController(
            RewindRegistry registry,
            KeyframeStore keyframes,
            InputSource inputs,
            EngineStepper engineStepper,
            int keyframeInterval,
            AudioManager audioManager,
            SectionProfiler profiler) {
        this.registry = Objects.requireNonNull(registry);
        this.keyframes = Objects.requireNonNull(keyframes);
        this.inputs = Objects.requireNonNull(inputs);
        this.engineStepper = Objects.requireNonNull(engineStepper);
        if (keyframeInterval <= 0) {
            throw new IllegalArgumentException(
                    "keyframeInterval must be > 0, got " + keyframeInterval);
        }
        this.keyframeInterval = keyframeInterval;
        this.gameplayCheckpointInterval = keyframeInterval;
        this.audioManager = audioManager;
        this.audioKeyframes = audioManager != null ? new AudioKeyframeStore() : null;
        this.segmentCache = new SegmentCache(keyframeInterval);
        this.currentFrame = 0;
        this.profiler = profiler;
        // Capture frame 0 so seekTo(0) always has a base.
        putKeyframe(0, registry.capture());
        captureAudioKeyframe(0);
    }

    /**
     * Adds gameplay-only checkpoints between audio keyframes to bound cold replay
     * work. Configure before stepping; durable audio snapshots keep their original
     * cadence. A divisor keeps each audio keyframe aligned with a gameplay one.
     */
    public void setGameplayCheckpointInterval(int interval) {
        if (interval <= 0 || keyframeInterval % interval != 0) {
            throw new IllegalArgumentException("gameplay interval must divide the keyframe interval");
        }
        if (currentFrame != 0) {
            throw new IllegalStateException("configure gameplay checkpoints before stepping");
        }
        gameplayCheckpointInterval = interval;
    }

    public int currentFrame() { return currentFrame; }

    /**
     * Consults the (possibly-absent) {@code "fademanager"} entry of a
     * candidate {@link CompositeSnapshot} for {@link FadeManagerSnapshot#isPoisoned()}.
     * A missing entry (no FadeManager registered, e.g. bare test registries)
     * is never poisoned.
     */
    private static boolean isPoisonedFadeSnapshot(CompositeSnapshot snapshot) {
        return isPoisonedFadeCapture(snapshot.get(FADE_MANAGER_KEY));
    }

    boolean hasUnrestorableFadeFloor() {
        return keyframes.latestAtOrBefore(earliestAvailableFrame())
                .map(entry -> isPoisonedFadeSnapshot(entry.snapshot()))
                .orElse(false);
    }

    private boolean isLiveFadePoisoned() {
        return isPoisonedFadeCapture(registry.captureEntry(FADE_MANAGER_KEY));
    }

    private static boolean isPoisonedFadeCapture(Object capture) {
        return capture instanceof FadeManagerSnapshot fade && fade.isPoisoned();
    }

    public void setDeterminismAuditor(RewindDeterminismAuditor auditor) {
        this.determinismAuditor = auditor;
    }

    public int earliestAvailableFrame() {
        // v1: trace mode — earliest accessible frame is whatever the
        // earliest stored keyframe is (typically 0).
        int e = keyframes.earliestFrame();
        return e < 0 ? 0 : e;
    }

    /**
     * Re-roots rewind history at the current frame after a committed level or
     * act boundary. This prevents seeks from replaying across incompatible
     * level-load state while keeping rewind available in the new segment.
     */
    public void resetBufferAtCurrentFrame() {
        dropDeferredAudioRestore();
        segmentCache.invalidate();
        clearKeyframes();
        hardwareClaimFloor = null;
        registry.retireHardwareClaimsWithoutHistory();
        putKeyframe(currentFrame, registry.capture());
        if (audioKeyframes != null) {
            audioKeyframes.clear();
            audioTimelineFrames.clear();
            captureAudioKeyframe(currentFrame);
        }
    }

    /**
     * Re-roots rewind history at frame 0 after a level/act boundary.
     * Unlike {@link #resetBufferAtCurrentFrame}, this also rewinds the
     * controller's {@code currentFrame} counter back to 0 so the new
     * segment starts with a clean rewind-counter origin. Callers must
     * separately reset the {@link InputSource} (e.g. discardAfter(0))
     * and any companion audio state to keep the two sides aligned.
     */
    public void resetToFrameZero() {
        dropDeferredAudioRestore();
        segmentCache.invalidate();
        clearKeyframes();
        hardwareClaimFloor = null;
        registry.retireHardwareClaimsWithoutHistory();
        currentFrame = 0;
        putKeyframe(0, registry.capture());
        if (audioKeyframes != null) {
            audioKeyframes.clear();
            audioTimelineFrames.clear();
            captureAudioKeyframe(0);
        }
    }

    /** Course replacement abandons speculative future state while preserving rewindable past. */
    public void invalidateCourseFuture() {
        // Reconstructing an old input segment must not invalidate the strip currently being built.
        if (replayDepth != 0) return;
        segmentCache.invalidate();
        discardKeyframesAfter(currentFrame);
        if (audioKeyframes != null) {
            audioKeyframes.discardAfter(currentFrame);
            audioTimelineFrames.tailMap(currentFrame, false).clear();
        }
    }

    /** Steps forward one frame, capturing a keyframe at the boundary. */
    public void step() {
        if (!replayAdmission.getAsBoolean()) { return; }
        historyOperationDepth++;
        try {
            stepAdmitted();
        } finally {
            historyOperationDepth--;
        }
    }

    private void stepAdmitted() {
        if (currentFrame + 1 >= inputs.frameCount()) {
            return;   // end of trace
        }
        commitDeferredAudioRestore();
        // Forward resume abandons the cached future branch. Reusing those
        // snapshots on a later backward step would restore stale state.
        segmentCache.invalidate();
        beginAudioFrame(currentFrame + 1);
        Bk2FrameInput in = inputs.read(currentFrame + 1);
        if (engineStepper.step(in) == com.openggf.LevelFrameResult.SETUP_ONLY) {
            discardAudioAfter(currentFrame);
            return;
        }
        currentFrame++;
        observeAudioTimelineFrame(currentFrame);
        if (currentFrame % gameplayCheckpointInterval == 0) {
            putKeyframe(currentFrame, registry.capture());
        }
        if (currentFrame % keyframeInterval == 0) {
            captureAudioKeyframe(currentFrame);
        }
    }

    /**
     * Records that the host visual loop has already advanced the engine by one
     * input frame. This keeps rewind history in sync without recursively
     * invoking {@link EngineStepper#step(com.openggf.debug.playback.Bk2FrameInput)}.
     *
     * @return true when the controller advanced its cursor, false at input end
     */
    public boolean recordExternalStep() {
        if (!replayAdmission.getAsBoolean()) { return false; }
        historyOperationDepth++;
        try {
            return recordExternalStepAdmitted();
        } finally {
            historyOperationDepth--;
        }
    }

    private boolean recordExternalStepAdmitted() {
        if (currentFrame + 1 >= inputs.frameCount()) {
            return false;
        }
        commitDeferredAudioRestore();
        currentFrame++;
        // Observe the completed host tick. Setting its audio clock to the
        // shorter rewind counter here made fade/load callbacks append behind
        // already-recorded commands before the host began its next tick.
        observeAudioTimelineFrame(currentFrame);
        segmentCache.invalidate();
        if (currentFrame % gameplayCheckpointInterval == 0) {
            putKeyframe(currentFrame, registry.capture());
        }
        if (currentFrame % keyframeInterval == 0) {
            captureAudioKeyframe(currentFrame);
            if (determinismAuditor != null) {
                auditLastSegment();
            }
        }
        return true;
    }

    private void auditLastSegment() {
        try {
            var prevOpt = keyframes.latestAtOrBefore(currentFrame - keyframeInterval);
            var liveOpt = keyframes.latestAtOrBefore(currentFrame);
            if (prevOpt.isEmpty() || liveOpt.isEmpty() || liveOpt.get().frame() != currentFrame) {
                return;
            }

            var prev = prevOpt.get();
            CompositeSnapshot live = liveOpt.get().snapshot();
            if (isPoisonedFadeSnapshot(prev.snapshot()) || isPoisonedFadeSnapshot(live)) {
                return;
            }
            boolean diverged = false;
            try (AudioReplayScope ignored = beginAudioReplay(
                    currentFrame, currentFrame, AudioReplayReason.SEEK)) {
                try {
                    restoreRetainedSnapshot(prev.snapshot());
                    primeStepperAtFrame(prev.frame());
                    int pos = prev.frame();
                    while (pos < currentFrame) {
                        stepReplayInput(inputs.read(pos + 1));
                        pos++;
                    }
                    diverged = determinismAuditor.report(
                            prev.frame(), currentFrame, live, registry.capture());
                } finally {
                    restoreRetainedSnapshot(live);
                    primeStepperAtFrame(currentFrame);
                    restoreAudioLogicalState(currentFrame);
                    beginAudioFrame(currentFrame);
                    afterAudioRestore(AudioPresentationPolicy.SUPPRESSED_INTERNAL_RESTORE);
                }
            }
            if (diverged) {
                determinismAuditor = null;
            }
        } catch (RuntimeException e) {
            LOGGER.warning("Live rewind determinism audit failed and will be disabled: "
                    + e);
            determinismAuditor = null;
        }
    }

    /**
     * Drops rewind history older than {@code retainedFrames}, aligned to a
     * retained keyframe so replay from the new earliest frame still has every
     * input row needed to reach current time. Audio retains the keyframe at
     * or before the gameplay floor, which can fall between audio boundaries.
     * The command timeline is pruned to that retained audio keyframe's
     * {@code commandEntryCount} so replay from every surviving gameplay
     * checkpoint still has its audio base and commands.
     *
     * @return the earliest retained frame after pruning
     */
    public int pruneHistoryToRetainFrames(int retainedFrames) {
        if (retainedFrames <= 0) {
            return earliestAvailableFrame();
        }
        int requestedEarliestFrame = currentFrame - retainedFrames;
        if (requestedEarliestFrame <= earliestAvailableFrame()) {
            return earliestAvailableFrame();
        }
        var retainedFloor = keyframes.latestAtOrBefore(requestedEarliestFrame);
        if (retainedFloor.isEmpty()) {
            return earliestAvailableFrame();
        }
        int retainedKeyframe = retainedFloor.get().frame();
        discardKeyframesBefore(retainedKeyframe);
        hardwareClaimFloor = retainedFloor.get().snapshot();
        registry.retireHardwareClaimsAtFloor(hardwareClaimFloor);
        if (audioKeyframes != null) {
            audioKeyframes.discardBeforeRetainingFloor(retainedKeyframe);
            audioTimelineFrames.headMap(retainedKeyframe, false).clear();
            AudioLogicalSnapshot earliestAudio = audioKeyframes.earliestSnapshot();
            if (earliestAudio != null) {
                audioManager.pruneAudioCommandsBefore(earliestAudio.commandEntryCount());
                if (earliestAudio.presentation().smpsSession() != null) {
                    AudioTimelineInternalAccess.pruneBefore(audioManager.commandTimeline(),
                            earliestAudio.presentation().smpsSession().nativeHistoryCursor());
                }
            }
        }
        return earliestAvailableFrame();
    }

    private void restoreRetainedSnapshot(CompositeSnapshot snapshot) {
        registry.restore(snapshot);
        // This capture may predate eviction even if its gameplay frame is
        // still retained. Apply the same floor during seek and replay audits.
        if (hardwareClaimFloor != null) {
            registry.retireHardwareClaimsAtFloor(hardwareClaimFloor);
        }
    }

    /**
     * Seeks to {@code targetFrame} by restoring the latest keyframe at or
     * before it, then stepping forward. Held-rewind callers should use
     * {@link #stepBackward()} for steady-state O(1) cost.
     */
    public void seekTo(int targetFrame) {
        if (!replayAdmission.getAsBoolean()) { return; }
        historyOperationDepth++;
        try {
            seekToAdmitted(targetFrame);
        } finally {
            historyOperationDepth--;
        }
    }

    private void seekToAdmitted(int targetFrame) {
        if (targetFrame == currentFrame) return;
        if (targetFrame < earliestAvailableFrame()) {
            targetFrame = earliestAvailableFrame();
        }
        final int clampedTarget = targetFrame;
        var floor = keyframes.latestAtOrBefore(clampedTarget).orElseThrow(
                () -> new IllegalStateException(
                        "no keyframe at or before " + clampedTarget));
        if (isPoisonedFadeSnapshot(floor.snapshot())) {
            throw new IllegalStateException("cannot seek from a keyframe with a pending fade completion");
        }
        CompositeSnapshot live = registry.capture();
        if (isPoisonedFadeSnapshot(live)) {
            throw new IllegalStateException("cannot seek while a live fade completion is pending");
        }
        int originalFrame = currentFrame;
        if (profiler != null) profiler.beginSection("rewind.seek");
        try (AudioReplayScope ignored = beginAudioReplay(
                originalFrame, clampedTarget, AudioReplayReason.SEEK)) {
            try {
                restoreRetainedSnapshot(floor.snapshot());
                // registry.restore closed rewind.restore in its finally; re-open rewind.seek.
                if (profiler != null) profiler.beginSection("rewind.seek");
                currentFrame = floor.frame();
                primeStepperAtFrame(currentFrame);
                while (currentFrame < clampedTarget) {
                    if (profiler != null) profiler.beginSection("rewind.tick");
                    try {
                        Bk2FrameInput in = inputs.read(currentFrame + 1);
                        stepReplayInput(in);
                        currentFrame++;
                    } finally {
                        if (profiler != null) profiler.endSection("rewind.tick");
                    }
                }
                if (isLiveFadePoisoned()) {
                    throw new IllegalStateException("cannot seek to a frame with a pending fade completion");
                }
            } catch (RuntimeException | Error seekFailure) {
                rollbackSeek(live, originalFrame, seekFailure);
                throw seekFailure;
            }
            segmentCache.invalidate();
            // After the loop, the last endSection("rewind.tick") cleared the
            // active section. Re-open rewind.seek for the audio bookkeeping tail.
            if (profiler != null) profiler.beginSection("rewind.seek");
            discardKeyframesAfter(currentFrame);
            discardAudioAfter(currentFrame);
            // The seek's own restore lands the committed target state, so any
            // restore deferred by held backward stepping is superseded here.
            dropDeferredAudioRestore();
            restoreAudioLogicalState(currentFrame);
            beginAudioFrame(currentFrame);
            if (audioManager != null) {
                audioManager.commitDeferredReverseLogicalRestore();
            }
            primeStepperAtFrame(currentFrame);
            afterAudioRestore(AudioPresentationPolicy.SUPPRESSED_INTERNAL_RESTORE);
        } finally {
            if (profiler != null) profiler.endSection("rewind.seek");
        }
    }

    private void rollbackSeek(CompositeSnapshot live, int originalFrame, Throwable seekFailure) {
        currentFrame = originalFrame;
        try {
            restoreRetainedSnapshot(live);
        } catch (RuntimeException | Error rollbackFailure) {
            if (rollbackFailure != seekFailure) {
                seekFailure.addSuppressed(rollbackFailure);
            }
        }
        if (profiler != null) profiler.beginSection("rewind.seek");
        try {
            primeStepperAtFrame(originalFrame);
        } catch (RuntimeException | Error primeFailure) {
            if (primeFailure != seekFailure) {
                seekFailure.addSuppressed(primeFailure);
            }
        }
        try {
            restoreAudioLogicalState(originalFrame);
            beginAudioFrame(originalFrame);
            afterAudioRestore(AudioPresentationPolicy.SUPPRESSED_INTERNAL_RESTORE);
        } catch (RuntimeException | Error audioFailure) {
            if (audioFailure != seekFailure) {
                seekFailure.addSuppressed(audioFailure);
            }
        }
    }

    /**
     * Rewinds one frame using the segment cache for amortised O(1) cost.
     * Returns false if already at {@code earliestAvailableFrame}.
     */
    public boolean stepBackward() {
        return stepBackwardFrames(1) > 0;
    }

    /**
     * Rewinds up to {@code maxSteps} frames, collapsing intermediate warm-cache
     * restores into a single committed restore at the final safe target frame
     * while preserving exact per-frame fade-poison clamping.
     *
     * @return the number of frames actually stepped backward ({@code 0..maxSteps})
     */
    int stepBackwardFrames(int maxSteps) {
        return stepBackwardFrames(maxSteps, null);
    }

    /**
     * Rewinds up to {@code maxSteps} frames, stopping immediately after any cold
     * expansion if {@code stopAfterColdStep} becomes true (e.g. a deferred
     * rewind boundary was queued during replay).
     */
    int stepBackwardFrames(int maxSteps, java.util.function.BooleanSupplier stopAfterColdStep) {
        if (maxSteps <= 0 || !replayAdmission.getAsBoolean()) { return 0; }
        int previousLimit = pendingStepBackwardLimit;
        var previousStop = pendingStepBackwardStopCondition;
        pendingStepBackwardLimit = maxSteps;
        pendingStepBackwardStopCondition = stopAfterColdStep;
        historyOperationDepth++;
        try {
            return stepBackwardAdmitted();
        } finally {
            historyOperationDepth--;
            pendingStepBackwardLimit = previousLimit;
            pendingStepBackwardStopCondition = previousStop;
        }
    }

    private int stepBackwardAdmitted() {
        int maxSteps = pendingStepBackwardLimit;
        var stopAfterColdStep = pendingStepBackwardStopCondition;
        int earliest = earliestAvailableFrame();
        if (currentFrame <= earliest) return 0;
        int originalFrame = currentFrame;
        int requestedTarget = Math.max(earliest, originalFrame - maxSteps);

        // Fast check when even the first backward frame is a cached poisoned clamp.
        CompositeSnapshot firstCached = segmentCache.cachedSnapshotAtOrNull(originalFrame - 1);
        if (firstCached != null && isPoisonedFadeSnapshot(firstCached)) return 0;
        if (isLiveFadePoisoned()) return 0;

        if (profiler != null) profiler.beginSection("rewind.step");
        try (AudioReplayScope ignored = beginAudioReplay(
                originalFrame, requestedTarget, AudioReplayReason.STEP_BACKWARD)) {
            int candidateFrame = originalFrame;
            CompositeSnapshot pendingRestore = null;
            CompositeSnapshot preExpansionSnapshot = null;
            boolean liveAlreadyAtTarget = false;
            boolean postRestoreCallbacksAlreadyRan = false;

            while (candidateFrame > requestedTarget) {
                int nextTarget = candidateFrame - 1;
                CompositeSnapshot cached = candidateFrame == originalFrame
                        ? firstCached
                        : segmentCache.cachedSnapshotAtOrNull(nextTarget);
                if (cached != null) {
                    if (isPoisonedFadeSnapshot(cached)) {
                        break;
                    }
                    candidateFrame = nextTarget;
                    pendingRestore = cached;
                    liveAlreadyAtTarget = false;
                    postRestoreCallbacksAlreadyRan = false;
                    continue;
                }

                // Cache miss: expand the segment containing nextTarget.
                // Search for the latest keyframe at or before nextTarget directly. The
                // historical interval floor is invalid after an unaligned boundary reset.
                final var floor = keyframes.latestAtOrBefore(nextTarget).orElseThrow();
                final int keyframeSnapshot = floor.frame();
                final var restoreSnapshot = floor.snapshot();
                if (isPoisonedFadeSnapshot(restoreSnapshot)) {
                    break;
                }

                // Capture the rollback point ONCE before the first live mutation in this
                // batch (so a second cold expansion in the same batch still rolls back to
                // originalFrame rather than an intermediate landing frame). Reuse an
                // existing immutable snapshot for originalFrame when already held in
                // segmentCache or lastCapturedKeyframeSnapshot.
                if (preExpansionSnapshot == null) {
                    preExpansionSnapshot = rollbackSnapshotFor(originalFrame);
                }
                final int[] pos = { originalFrame };
                boolean landedCleanly;
                try {
                    landedCleanly = segmentCache.expandToLiveTarget(
                            nextTarget,
                            restoreSnapshot,
                            keyframeSnapshot,
                            () -> {
                                restoreRetainedSnapshot(restoreSnapshot);
                                // registry.restore closed rewind.restore in its finally; re-open
                                // rewind.step so primeStepperAtFrame credits to it instead of
                                // falling into the unattributed gap before rewind.tick opens.
                                if (profiler != null) profiler.beginSection("rewind.step");
                                pos[0] = keyframeSnapshot;
                                primeStepperAtFrame(pos[0]);
                            },
                            () -> {
                                if (profiler != null) profiler.beginSection("rewind.tick");
                                try {
                                    Bk2FrameInput in = inputs.read(pos[0] + 1);
                                    stepReplayInput(in);
                                    pos[0]++;
                                    // On happy path, registry.capture() opens rewind.capture which
                                    // implicitly ends rewind.tick (recording its delta) before
                                    // the finally fires. The finally then no-ops.
                                    return registry.capture();
                                } finally {
                                    if (profiler != null) profiler.endSection("rewind.tick");
                                }
                            },
                            () -> {
                                if (profiler != null) profiler.beginSection("rewind.tick");
                                try {
                                    Bk2FrameInput in = inputs.read(pos[0] + 1);
                                    stepReplayInput(in);
                                    pos[0]++;
                                } finally {
                                    if (profiler != null) profiler.endSection("rewind.tick");
                                }
                            },
                            this::isLiveFadePoisoned,
                            registry::capture);
                } catch (RuntimeException | Error expansionFailure) {
                    currentFrame = originalFrame;
                    try {
                        restoreRetainedSnapshot(preExpansionSnapshot);
                    } catch (RuntimeException | Error rollbackFailure) {
                        if (rollbackFailure != expansionFailure) {
                            expansionFailure.addSuppressed(rollbackFailure);
                        }
                    }
                    // registry.restore closes rewind.restore in its finally, even
                    // when rollback fails. Re-open the parent before re-priming.
                    if (profiler != null) profiler.beginSection("rewind.step");
                    try {
                        primeStepperAtFrame(originalFrame);
                    } catch (RuntimeException | Error primeFailure) {
                        if (primeFailure != expansionFailure) {
                            expansionFailure.addSuppressed(primeFailure);
                        }
                    }
                    throw expansionFailure;
                }

                if (!landedCleanly) {
                    // Committing here would leave a still-in-flight, callback-
                    // bearing fade resting as the live state -- FadeManager.restore()
                    // never restores the transient onFadeComplete callback, so the
                    // fade would be stuck faded forever with nothing left to un-fade
                    // it (see FadeManagerSnapshot.isPoisoned()). Refuse exactly like
                    // hitting earliestAvailableFrame(): clamp here rather than
                    // stepping onto (or skipping past) the poisoned frame.
                    if (candidateFrame == originalFrame) {
                        restoreRetainedSnapshot(preExpansionSnapshot);
                        // registry.restore closed rewind.restore in its finally; re-open
                        // rewind.step to bracket the re-priming below.
                        if (profiler != null) profiler.beginSection("rewind.step");
                        primeStepperAtFrame(currentFrame);
                        return 0;
                    }
                    // We already advanced cleanly through earlier warm frames before
                    // hitting the poisoned cold frame; commit the last safe warm frame.
                    liveAlreadyAtTarget = false;
                    break;
                }

                candidateFrame = nextTarget;
                pendingRestore = (nextTarget == keyframeSnapshot) ? restoreSnapshot : null;
                liveAlreadyAtTarget = true;
                postRestoreCallbacksAlreadyRan = (nextTarget == keyframeSnapshot);
                if (stopAfterColdStep != null && stopAfterColdStep.getAsBoolean()) {
                    break;
                }
            }

            if (candidateFrame == originalFrame) {
                return 0;
            }

            if (!liveAlreadyAtTarget) {
                restoreRetainedSnapshot(pendingRestore);
            } else if (!postRestoreCallbacksAlreadyRan) {
                // Live engine is already at candidateFrame via keyframe restore + replay.
                // Run post-restore hooks and floor claim retirement without paying for a
                // redundant full snapshot capture + restore of the exact live state.
                registry.runPostRestoreCallbacks();
                if (hardwareClaimFloor != null) {
                    registry.retireHardwareClaimsAtFloor(hardwareClaimFloor);
                }
            }
            // registry.restore closed its rewind.restore in its own finally,
            // leaving no active section. Re-open rewind.step so the audio
            // bookkeeping tail credits to it. No re-open is needed between
            // snapshotAt return and registry.restore: nothing measurable
            // happens between them (trivial reference assignment).
            if (profiler != null) profiler.beginSection("rewind.step");
            currentFrame = candidateFrame;
            discardKeyframesAfter(currentFrame);
            discardAudioAfter(currentFrame);
            // While reverse audio presentation is active (held rewind), the
            // audible output comes from the PcmHistoryRing, not the logical
            // SMPS driver state, so the expensive logical restore is deferred
            // until the rewind commits (release, seek, forward resume, or
            // buffer re-root) via commitDeferredAudioRestore().
            if (shouldDeferAudioRestore()) {
                audioRestoreDeferred = true;
            } else {
                audioRestoreDeferred = false;
                restoreAudioLogicalState(currentFrame);
            }
            beginAudioFrame(currentFrame);
            primeStepperAtFrame(currentFrame);
            afterAudioRestore(AudioPresentationPolicy.SUPPRESSED_INTERNAL_RESTORE);
            return originalFrame - currentFrame;
        } finally {
            if (profiler != null) profiler.endSection("rewind.step");
        }
    }

    /**
     * Returns an immutable rollback snapshot for {@code frame} (always the live
     * {@code originalFrame} before the batch's first mutation). Reusing
     * {@code lastCapturedKeyframeSnapshot} assumes no unrecorded gameplay mutation
     * occurred at {@code frame} after {@link #putKeyframe(int, CompositeSnapshot)}
     * captured that boundary — the same frame-boundary invariant required by all
     * rewind history operations.
     */
    private CompositeSnapshot rollbackSnapshotFor(int frame) {
        CompositeSnapshot cached = segmentCache.cachedSnapshotAtOrNull(frame);
        if (cached != null) {
            return cached;
        }
        if (frame == lastCapturedKeyframeFrame && lastCapturedKeyframeSnapshot != null) {
            return lastCapturedKeyframeSnapshot;
        }
        return registry.capture();
    }

    private void putKeyframe(int frame, CompositeSnapshot snapshot) {
        keyframes.put(frame, snapshot);
        lastCapturedKeyframeFrame = frame;
        lastCapturedKeyframeSnapshot = snapshot;
    }

    private void clearKeyframes() {
        keyframes.clear();
        lastCapturedKeyframeFrame = -1;
        lastCapturedKeyframeSnapshot = null;
    }

    private void discardKeyframesAfter(int frame) {
        keyframes.discardAfter(frame);
        if (lastCapturedKeyframeFrame > frame) {
            lastCapturedKeyframeFrame = -1;
            lastCapturedKeyframeSnapshot = null;
        }
    }

    private void discardKeyframesBefore(int frame) {
        keyframes.discardBefore(frame);
        if (lastCapturedKeyframeFrame < frame) {
            lastCapturedKeyframeFrame = -1;
            lastCapturedKeyframeSnapshot = null;
        }
    }

    /**
     * Performs the logical audio restore that was deferred during held-rewind
     * backward stepping, landing exactly one restore at the committed frame.
     * Invoked automatically on every forward-resume path through this
     * controller (level-boundary re-roots instead {@link
     * #dropDeferredAudioRestore() drop} the pending restore); held-rewind
     * hosts must call it before issuing a non-suppressed
     * {@code afterRewindRestore} so the presentation cleanup
     * (stopAllSfx / restoreMusic / stopPlayback) acts on committed-frame state.
     */
    public void commitDeferredAudioRestore() {
        if (!audioRestoreDeferred) {
            return;
        }
        audioRestoreDeferred = false;
        restoreAudioLogicalState(currentFrame);
        beginAudioFrame(currentFrame);
        if (audioManager != null) {
            audioManager.commitDeferredReverseLogicalRestore();
        }
    }

    /**
     * Arms or disarms continuous PCM rewind-history recording via the
     * constructor-injected {@link AudioManager} collaborator. Package-private:
     * {@code com.openggf.game.rewind} is a runtime-owned framework package
     * that must not reach audio through the {@code GameServices} static
     * facade, so held-rewind hosts in this package (e.g. {@code
     * LiveRewindManager}) go through the controller's own explicit
     * collaborator instead.
     */
    void setRewindHistoryArmed(boolean armed) {
        if (audioManager != null) {
            audioManager.setRewindHistoryArmed(armed);
        }
    }

    /** See {@link #setRewindHistoryArmed}; clears the ring at a hard boundary. */
    void clearPcmHistory() {
        if (audioManager != null) {
            audioManager.clearPcmHistory();
        }
    }

    /**
     * Severs a held rewind's pre-boundary logical restore and prepares the
     * already initialized post-boundary dual audio state for transactional
     * reverse release. Repeated calls retry the exact fresh prepared token.
     */
    boolean preparePostBoundaryAudioRelease() {
        audioRestoreDeferred = false;
        return audioManager == null
                || audioManager.preparePostBoundaryReverseRelease();
    }

    /**
     * Discards a pending deferred restore without applying it. Buffer re-roots
     * follow a committed level/act boundary whose load path has already
     * reinitialized audio for the new level ({@code LevelManager.loadLevel}
     * runs its init steps — including fresh audio init — before
     * {@code resetToFrameZero}; seamless transitions likewise precede
     * {@code resetBufferAtCurrentFrame}). A deferred commit must never run
     * after audio has been freshly reinitialized for a new level: committing
     * the stale pre-rewind state here would overwrite the fresh state and
     * capture it into the re-rooted audio keyframe.
     */
    private void dropDeferredAudioRestore() {
        audioRestoreDeferred = false;
    }

    /**
     * The gate intentionally keys off reverse-presentation state: the
     * held-rewind hosts (LiveRewindManager / TraceSessionLauncher) own that
     * lifecycle and bracket exactly the window where audible output comes from
     * the PcmHistoryRing, while non-presentation backward stepping (e.g. trace
     * tooling via PlaybackController) must stay eager.
     */
    private boolean shouldDeferAudioRestore() {
        return audioManager != null && audioManager.isReverseAudioPresentationActive();
    }

    private AudioReplayScope beginAudioReplay(int fromFrame, int targetFrame, AudioReplayReason reason) {
        if (audioManager == null) {
            return () -> {};
        }
        return audioManager.beginRewindReplay(fromFrame, targetFrame, reason);
    }

    boolean afterAudioRestore(AudioPresentationPolicy policy) {
        return audioManager == null
                || audioManager.afterRewindRestore(currentFrame, policy);
    }

    private void beginAudioFrame(int frame) {
        if (audioManager != null) {
            audioManager.beginCommandTimelineFrame(audioTimelineFrame(frame));
        }
    }

    private void discardAudioAfter(int frame) {
        if (audioManager != null) {
            audioManager.discardAudioCommandsAfter(audioTimelineFrame(frame));
            audioKeyframes.discardAfter(frame);
            audioTimelineFrames.tailMap(frame, false).clear();
        }
    }

    private void captureAudioKeyframe(int frame) {
        if (audioKeyframes != null) {
            observeAudioTimelineFrame(frame);
            audioKeyframes.capture(frame, audioManager);
        }
    }

    private void restoreAudioLogicalState(int frame) {
        if (audioKeyframes != null) {
            audioKeyframes.replayToLogicalState(audioManager, frame, audioTimelineFrame(frame));
        }
    }

    private void observeAudioTimelineFrame(int frame) {
        if (audioManager != null) {
            audioTimelineFrames.put(frame, audioManager.commandTimeline().currentFrame());
        }
    }

    private long audioTimelineFrame(int frame) {
        var floor = audioTimelineFrames.floorEntry(frame);
        // A not-yet-recorded internal step advances one audio frame from its
        // predecessor. Restores/external frames use their exact observed clock.
        return floor == null ? frame : floor.getValue() + (frame - floor.getKey());
    }

    private void primeStepperAtFrame(int frame) {
        if (engineStepper instanceof RewindSeekAwareEngineStepper seekAware) {
            seekAware.restoreToFrame(frame, inputs.read(frame));
        }
    }

    private void stepReplayInput(Bk2FrameInput input) {
        replayDepth++;
        try {
            while (engineStepper.step(input) == com.openggf.LevelFrameResult.SETUP_ONLY) {
                // Initial Process_Sprites consumes no input row or rewind time.
            }
        } finally {
            replayDepth--;
        }
    }
}
