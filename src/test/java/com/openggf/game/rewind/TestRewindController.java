package com.openggf.game.rewind;

import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.FadeManagerSnapshot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TestRewindController {

    private static CompositeSnapshot snap(int marker) {
        var e = new LinkedHashMap<String, Object>();
        e.put("marker", marker);
        return new CompositeSnapshot(e);
    }

    @Test
    void stepForwardCapturesKeyframesAtIntervals() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);
        AtomicInteger stepCount = new AtomicInteger();
        EngineStepper stepper = (in) -> {
            stepCount.incrementAndGet();
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        };

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 3);
        assertEquals(0, rc.currentFrame());

        // Step to frame 3 — should capture keyframe
        for (int i = 0; i < 3; i++) rc.step();
        assertEquals(3, rc.currentFrame());
        assertTrue(keyframes.latestAtOrBefore(3).isPresent());

        // Step to frame 6 — should capture another keyframe
        for (int i = 0; i < 3; i++) rc.step();
        assertEquals(6, rc.currentFrame());
        assertTrue(keyframes.latestAtOrBefore(6).isPresent());
    }

    @Test
    void seekToRestoresStateAndStepsForward() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);
        AtomicInteger state = new AtomicInteger(0);
        EngineStepper stepper = (in) -> {
            state.incrementAndGet();
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        };

        // Register a simple snapshottable
        reg.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "state"; }
            @Override public Integer capture() { return state.get(); }
            @Override public void restore(Integer s) { state.set(s); }
        });

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 5);

        // Step to frame 5
        for (int i = 0; i < 5; i++) rc.step();
        assertEquals(5, state.get());

        // Seek to frame 3: should restore to state 0, step 3 times
        rc.seekTo(3);
        assertEquals(3, rc.currentFrame());
        assertEquals(3, state.get());
    }

    @Test
    void seekToPrimesSeekAwareStepperAtRestoredKeyframeBeforeReplay() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);
        SeekAwareStepper stepper = new SeekAwareStepper();

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 3);
        for (int i = 0; i < 5; i++) {
            rc.step();
        }
        stepper.steppedFrames.clear();

        rc.seekTo(4);

        assertEquals(3, stepper.firstRestoredFrame,
                "Stepper must be primed to the restored keyframe before replaying target frames");
        assertEquals(3, stepper.firstRestoredInputFrame);
        assertEquals(List.of(4), stepper.steppedFrames);
    }

    @Test
    void stepBackwardWithinSegmentIsCacheHit() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(100);
        AtomicInteger stepInvocations = new AtomicInteger();
        EngineStepper stepper = (in) -> {
            stepInvocations.incrementAndGet();
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        };

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 10);

        // Step forward to frame 15
        for (int i = 0; i < 15; i++) rc.step();
        assertEquals(15, rc.currentFrame());
        int stepsAfterForward = stepInvocations.get();

        // Step backward to frame 12 (same segment): should not step forward more times
        rc.stepBackward();
        rc.stepBackward();
        rc.stepBackward();
        assertEquals(12, rc.currentFrame());
        // stepInvocations should only increase by the segment expansion cost,
        // not by 3 additional steps for the 3 backward calls
        int stepsAfterBackward = stepInvocations.get();
        // Expansion of segment [10, 20): need to step from frame 10 to target frame 12
        // Forward steps: 0->1...1->15 (15 steps), segment expansion: 10->12 (2 steps to 12)
        // Actually: initial 15 forward steps + 4 steps to expand to offset 4 (steps 11-14)
        assertTrue(stepsAfterBackward < stepsAfterForward + 10,
                "segment cache should cost O(1) per backward step, not O(n)");
    }

    @Test
    void warmStepBackwardHitSkipsKeyframeFloorLookupAndExpansionCallbacks() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicInteger captures = new AtomicInteger();
        AtomicInteger restores = new AtomicInteger();
        reg.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "state"; }
            @Override public Integer capture() { captures.incrementAndGet(); return state.get(); }
            @Override public void restore(Integer snapshot) { restores.incrementAndGet(); state.set(snapshot); }
        });
        CountingKeyframeStore keyframes = new CountingKeyframeStore();
        AtomicInteger stepInvocations = new AtomicInteger();
        EngineStepper stepper = in -> {
            stepInvocations.incrementAndGet();
            state.incrementAndGet();
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        };
        RewindController rc = new RewindController(reg, keyframes, new FakeInputSource(100), stepper, 10);
        for (int i = 0; i < 15; i++) rc.step();

        assertTrue(rc.stepBackward(), "cold access expands the segment");
        int floorLookupsAfterExpansion = keyframes.floorLookups.get();
        captures.set(0);
        restores.set(0);
        int stepsAfterExpansion = stepInvocations.get();

        assertTrue(rc.stepBackward(), "next frame is a warm cache hit");

        assertEquals(floorLookupsAfterExpansion, keyframes.floorLookups.get(),
                "warm hit must not allocate Optional/Entry through the keyframe store");
        assertEquals(0, captures.get(), "warm hit must not run expansion capture callbacks");
        assertEquals(1, restores.get(), "warm hit still commits exactly one target restore");
        assertEquals(stepsAfterExpansion, stepInvocations.get(), "warm hit must not replay a tick");
        assertEquals(13, rc.currentFrame());
        assertEquals(13, state.get(), "restored state fingerprint must match the target frame");
    }

    @Test
    void forwardResumeInvalidatesWarmBackwardCache() {
        CountingKeyframeStore keyframes = new CountingKeyframeStore();
        RewindController rc = new RewindController(
                new RewindRegistry(), keyframes, new FakeInputSource(100),
                in -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME, 10);
        for (int i = 0; i < 15; i++) rc.step();
        assertTrue(rc.stepBackward());
        assertTrue(rc.stepBackward());
        int warmLookupCount = keyframes.floorLookups.get();

        rc.step();
        assertTrue(rc.stepBackward());

        assertEquals(warmLookupCount + 1, keyframes.floorLookups.get(),
                "normal forward resume must invalidate snapshots from the abandoned future");
    }

    @Test
    void stepBackwardAcrossSegmentBoundaryRebuilds() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(100);
        AtomicInteger stepInvocations = new AtomicInteger();
        EngineStepper stepper = (in) -> {
            stepInvocations.incrementAndGet();
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        };

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 10);

        // Step forward to frame 15
        for (int i = 0; i < 15; i++) rc.step();

        // Step backward across segment boundary to frame 5
        rc.seekTo(5);
        assertEquals(5, rc.currentFrame());
    }

    @Test
    void seekToEarlierFrameDiscardsFutureKeyframes() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(20);
        EngineStepper stepper = (in) -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME;

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 3);
        for (int i = 0; i < 6; i++) rc.step();
        assertEquals(6, keyframes.latestAtOrBefore(99).orElseThrow().frame());

        rc.seekTo(4);

        assertEquals(3, keyframes.latestAtOrBefore(99).orElseThrow().frame(),
                "rewinding abandons keyframes from the previous future branch");
    }

    @Test
    void stepBackwardDiscardsFutureKeyframes() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(20);
        EngineStepper stepper = (in) -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME;

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 3);
        for (int i = 0; i < 6; i++) rc.step();
        assertEquals(6, keyframes.latestAtOrBefore(99).orElseThrow().frame());

        assertTrue(rc.stepBackward());

        assertEquals(3, keyframes.latestAtOrBefore(99).orElseThrow().frame(),
                "one-frame rewind abandons keyframes beyond the restored frame");
    }

    @Test
    void earliestAvailableFrameClampsSeekTo() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);
        EngineStepper stepper = (in) -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME;

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 5);
        rc.seekTo(-5);  // Request before earliest frame
        assertEquals(0, rc.currentFrame());
    }

    @Test
    void stepBackwardReturnsFalseAtEarliestFrame() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);
        EngineStepper stepper = (in) -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME;

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 5);
        assertFalse(rc.stepBackward(), "should return false at earliest frame");
    }

    @Test
    void stepBackwardClampsBeforeCommittingToAPoisonedFadeFrame() {
        RewindRegistry reg = new RewindRegistry();
        FadeManager fadeManager = new FadeManager();
        reg.register(fadeManager);
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(100);
        AtomicBoolean fadeStarted = new AtomicBoolean(false);
        AtomicInteger completions = new AtomicInteger();
        EngineStepper stepper = (in) -> {
            if (in.frameIndex() == 10 && !fadeStarted.get()) {
                fadeStarted.set(true);
                // holdFrames=0, totalDuration=0 (default 21-frame fade):
                // FADING_TO_BLACK -> auto HOLD_BLACK -> callback fires and
                // clears onFadeComplete, all with a real completion callback
                // still pending until it runs.
                fadeManager.startFadeToBlack(completions::incrementAndGet, 0, 0);
            }
            fadeManager.update();
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        };

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 5);
        for (int i = 0; i < 40; i++) {
            rc.step();
        }
        assertEquals(1, completions.get(),
                "fixture assumption: the fade's completion callback has already fired by frame 40");

        int stepsTaken = 0;
        while (rc.stepBackward()) {
            stepsTaken++;
            assertFalse(stepsTaken > 100, "stepBackward should clamp, not loop forever");
        }

        // Frames [10, 30] have a pending completion. Reaching safe frame 34
        // would first restore unsafe keyframe 30 and lose that callback, so
        // held rewind clamps at the next safe checkpoint, frame 35.
        assertEquals(35, rc.currentFrame(),
                "held rewind must refuse an unsafe replay floor before restoring it");

        // Release resumes cleanly: stepping forward again must not throw or
        // leave FadeManager stuck, and must not re-run the (already-fired)
        // completion callback.
        assertDoesNotThrow(rc::step);
        assertEquals(36, rc.currentFrame());
        assertEquals(1, completions.get(),
                "resuming forward from the clamped frame must not re-fire the fade completion callback");
    }

    @Test
    void cachedPoisonedTargetDoesNotRepeatFloorCaptureRestoreOrReplay() {
        AtomicInteger state = new AtomicInteger();
        AtomicInteger captures = new AtomicInteger();
        AtomicInteger restores = new AtomicInteger();
        AtomicInteger steps = new AtomicInteger();
        RewindRegistry reg = new RewindRegistry();
        reg.register(new RewindSnapshottable<FadeManagerSnapshot>() {
            @Override public String key() { return "fademanager"; }
            @Override public FadeManagerSnapshot capture() {
                captures.incrementAndGet();
                return fadeSnapshot(state.get(), state.get() == 6);
            }
            @Override public void restore(FadeManagerSnapshot snapshot) {
                restores.incrementAndGet();
                state.set(snapshot.frameCount());
            }
        });
        CountingKeyframeStore keyframes = new CountingKeyframeStore();
        RewindController rc = new RewindController(
                reg, keyframes, new FakeInputSource(30), in -> {
                    steps.incrementAndGet();
                    state.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 5);
        for (int i = 0; i < 7; i++) rc.step();

        assertFalse(rc.stepBackward(), "cold expansion discovers and rejects poisoned frame 6");
        assertEquals(7, rc.currentFrame());
        assertEquals(7, state.get(), "cold rejection rolls live state back");
        int floorCount = keyframes.floorLookups.get();
        captures.set(0);
        restores.set(0);
        int stepCount = steps.get();

        assertFalse(rc.stepBackward(), "cached poisoned target remains a clamp");

        assertEquals(floorCount, keyframes.floorLookups.get());
        assertEquals(0, captures.get());
        assertEquals(0, restores.get());
        assertEquals(stepCount, steps.get());
        assertEquals(7, rc.currentFrame());
        assertEquals(7, state.get());
    }

    @Test
    void resetBufferAtBoundaryMakesCurrentFrameEarliestAvailable() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(100);
        EngineStepper stepper = (in) -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME;

        RewindController rc = new RewindController(reg, keyframes, inputs, stepper, 10);
        for (int i = 0; i < 25; i++) rc.step();

        rc.resetBufferAtCurrentFrame();

        assertEquals(25, rc.earliestAvailableFrame());
        assertFalse(rc.stepBackward(), "level and act boundaries must not rewind into the previous buffer");
    }

    @Test
    void recordExternalStepAdvancesWithoutInvokingStepper() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);
        AtomicInteger stepInvocations = new AtomicInteger();

        RewindController rc = new RewindController(
                reg,
                keyframes,
                inputs,
                in -> {
                    stepInvocations.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                },
                3);

        assertTrue(rc.recordExternalStep());
        assertEquals(1, rc.currentFrame());
        assertEquals(0, stepInvocations.get(),
                "external recording must not recurse through the engine stepper");
    }

    @Test
    void recordExternalStepCapturesKeyframesAtIntervals() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(10);

        RewindController rc = new RewindController(
                reg, keyframes, inputs,
                in -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME, 3);

        assertTrue(rc.recordExternalStep());
        assertTrue(rc.recordExternalStep());
        assertTrue(rc.recordExternalStep());

        assertEquals(3, rc.currentFrame());
        assertTrue(keyframes.latestAtOrBefore(3).isPresent(),
                "externally advanced visual playback still needs periodic rewind keyframes");
    }

    @Test
    void pruneHistoryAlignsToEarlierKeyframeBoundary() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(200);

        RewindController rc = new RewindController(
                reg, keyframes, inputs,
                in -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME, 10);
        for (int i = 0; i < 35; i++) {
            rc.step();
        }

        int earliest = rc.pruneHistoryToRetainFrames(12);

        assertEquals(20, earliest,
                "retention must keep the keyframe at or before the requested horizon");
        assertTrue(keyframes.latestAtOrBefore(19).isEmpty());
        assertEquals(20, keyframes.latestAtOrBefore(20).orElseThrow().frame());
        assertEquals(30, keyframes.latestAtOrBefore(99).orElseThrow().frame());
    }

    @Test
    void pruneHistoryDoesNotDiscardWhenWithinRetentionWindow() {
        RewindRegistry reg = new RewindRegistry();
        InMemoryKeyframeStore keyframes = new InMemoryKeyframeStore();
        InputSource inputs = new FakeInputSource(20);

        RewindController rc = new RewindController(
                reg, keyframes, inputs,
                in -> com.openggf.LevelFrameResult.GAMEPLAY_FRAME, 10);
        for (int i = 0; i < 5; i++) {
            rc.step();
        }

        assertEquals(0, rc.pruneHistoryToRetainFrames(60));
        assertEquals(0, keyframes.earliestFrame());
    }

    @Test
    void intermediateCheckpointsBoundColdReplayAcrossHistoryAndBranches() {
        RewindRegistry registry = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicInteger steps = new AtomicInteger();
        registry.register(new RewindSnapshottable<Integer>() {
            public String key() { return "counter"; }
            public Integer capture() { return state.get(); }
            public void restore(Integer value) { state.set(value); }
        });
        RewindController controller = new RewindController(registry,
                new InMemoryKeyframeStore(), new FakeInputSource(300), in -> {
                    state.incrementAndGet();
                    steps.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 60);
        controller.setGameplayCheckpointInterval(10);
        for (int frame = 1; frame <= 180; frame++) {
            state.incrementAndGet();
            assertTrue(controller.recordExternalStep());
        }
        assertEquals(50, controller.pruneHistoryToRetainFrames(125));
        for (int frame = 179; frame >= 50; frame--) {
            int before = steps.get();
            assertTrue(controller.stepBackward());
            assertTrue(steps.get() - before <= 9, "cold replay exceeds nine ticks at " + frame);
            assertEquals(frame, state.get());
        }
        assertFalse(controller.stepBackward());
        // A new future and an unaligned boundary must not resurrect cached state.
        for (int frame = 51; frame <= 67; frame++) controller.step();
        controller.resetBufferAtCurrentFrame();
        for (int frame = 68; frame <= 81; frame++) controller.step();
        for (int frame = 80; frame >= 67; frame--) {
            int before = steps.get();
            assertTrue(controller.stepBackward());
            assertTrue(steps.get() - before <= 9);
            assertEquals(frame, state.get());
        }
        assertFalse(controller.stepBackward());
    }

    @Test
    void rejectedEntriesDoNotRestoreCaptureAdvanceOrEvictWarmHistory() {
        AtomicInteger state = new AtomicInteger();
        AtomicInteger restores = new AtomicInteger();
        AtomicInteger captures = new AtomicInteger();
        RewindRegistry registry = new RewindRegistry();
        registry.register(new RewindSnapshottable<Integer>() {
            public String key() { return "state"; }
            public Integer capture() { captures.incrementAndGet(); return state.get(); }
            public void restore(Integer value) { restores.incrementAndGet(); state.set(value); }
        });
        AtomicInteger steps = new AtomicInteger();
        RewindController controller = new RewindController(registry, new InMemoryKeyframeStore(),
                new FakeInputSource(30), in -> {
                    steps.incrementAndGet();
                    state.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 10);
        for (int i = 0; i < 8; i++) controller.step();
        assertTrue(controller.stepBackward());
        assertEquals(7, state.get());
        int oldCaptures = captures.get(), oldRestores = restores.get(), oldSteps = steps.get();
        controller.setReplayAdmission(() -> false);

        controller.seekTo(0);
        controller.step();
        assertFalse(controller.stepBackward());
        assertFalse(controller.recordExternalStep());
        new PlaybackController(controller).stepForwardOnce();

        assertEquals(7, controller.currentFrame());
        assertEquals(7, state.get());
        assertEquals(oldCaptures, captures.get());
        assertEquals(oldRestores, restores.get());
        assertEquals(oldSteps, steps.get());
        controller.setReplayAdmission(() -> true);
        assertTrue(controller.stepBackward());
        assertEquals(oldSteps, steps.get(), "rejected entries must leave the warm strip intact");
    }

    @Test
    void admittedPauseConsumesInputButSetupRetriesTheSameReplayRow() {
        AtomicBoolean setup = new AtomicBoolean(true);
        List<Integer> rows = new ArrayList<>();
        RewindController controller = new RewindController(new RewindRegistry(),
                new InMemoryKeyframeStore(), new FakeInputSource(10), in -> {
                    rows.add(in.frameIndex());
                    if (setup.getAndSet(false)) return com.openggf.LevelFrameResult.SETUP_ONLY;
                    return com.openggf.LevelFrameResult.PAUSED;
                }, 5);
        controller.step();
        assertEquals(0, controller.currentFrame());
        controller.step();
        assertEquals(1, controller.currentFrame());
        controller.step();
        assertEquals(2, controller.currentFrame());
        rows.clear();
        setup.set(true);
        controller.seekTo(1);
        assertEquals(List.of(1, 1), rows);
        assertEquals(1, controller.currentFrame());
    }

    @Test
    void stepBackwardFramesCollapsesWarmRestoresAndClampsBeforePoisonedFade() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicInteger restores = new AtomicInteger();
        AtomicInteger postRestores = new AtomicInteger();
        reg.register(new RewindSnapshottable<FadeManagerSnapshot>() {
            @Override public String key() { return "fademanager"; }
            @Override public FadeManagerSnapshot capture() {
                return fadeSnapshot(state.get(), state.get() == 11);
            }
            @Override public void restore(FadeManagerSnapshot snapshot) {
                restores.incrementAndGet();
                state.set(snapshot.frameCount());
            }
        });
        reg.registerPostRestoreCallback("post", postRestores::incrementAndGet);
        RewindController rc = new RewindController(
                reg, new InMemoryKeyframeStore(), new FakeInputSource(60), in -> {
                    state.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 10);
        for (int i = 0; i < 18; i++) rc.step();

        // Warm the [10..17] strip with one backward step.
        assertTrue(rc.stepBackward());
        assertEquals(17, rc.currentFrame());
        restores.set(0);
        postRestores.set(0);

        // Step back 3 warm frames (17 -> 14): must commit with exactly one restore.
        assertEquals(3, rc.stepBackwardFrames(3));
        assertEquals(14, rc.currentFrame());
        assertEquals(14, state.get());
        assertEquals(1, restores.get(), "batched warm rewind must commit only the final target restore");
        assertEquals(1, postRestores.get());

        // Step back 5 frames across poisoned frame 11: must stop at safe frame 12.
        restores.set(0);
        assertEquals(2, rc.stepBackwardFrames(5));
        assertEquals(12, rc.currentFrame());
        assertEquals(12, state.get());
        assertEquals(1, restores.get());
        assertEquals(0, rc.stepBackwardFrames(2), "clamped frame must reject further backward steps");
        assertEquals(12, rc.currentFrame());
        assertEquals(12, state.get());
    }

    @Test
    void steadyStateSegmentBoundaryMissSkipsRollbackAndTrailingCaptureRestore() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicInteger captures = new AtomicInteger();
        AtomicInteger restores = new AtomicInteger();
        AtomicInteger postRestores = new AtomicInteger();
        AtomicInteger steps = new AtomicInteger();
        reg.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "state"; }
            @Override public Integer capture() { captures.incrementAndGet(); return state.get(); }
            @Override public void restore(Integer snapshot) { restores.incrementAndGet(); state.set(snapshot); }
        });
        reg.registerPostRestoreCallback("post", postRestores::incrementAndGet);
        RewindController rc = new RewindController(
                reg, new InMemoryKeyframeStore(), new FakeInputSource(60), in -> {
                    steps.incrementAndGet();
                    state.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 10);
        for (int i = 0; i < 20; i++) rc.step();
        assertEquals(20, rc.currentFrame());

        // Frame 20 is an exact keyframe; stepping back to 19 expands [10..19]:
        // 0 rollback capture (reuses keyframe 20), 1 restore (keyframe 10),
        // 9 replay ticks (11..19), 8 cached captures (11..18; 19 is live target),
        // and post-restore callbacks still run once on the live target.
        captures.set(0);
        restores.set(0);
        postRestores.set(0);
        steps.set(0);

        assertTrue(rc.stepBackward());
        assertEquals(19, rc.currentFrame());
        assertEquals(19, state.get());
        assertEquals(9, steps.get());
        assertEquals(1, restores.get(), "clean cold expansion must not redundantly restore the live target");
        assertEquals(8, captures.get(), "clean cold expansion must skip both rollback and trailing captures");
        assertEquals(2, postRestores.get(), "keyframe restore and final live-target commit both notify callbacks");

        // Stepping back to 18 must now be a warm hit on the cached strip.
        captures.set(0);
        restores.set(0);
        steps.set(0);
        assertTrue(rc.stepBackward());
        assertEquals(18, rc.currentFrame());
        assertEquals(18, state.get());
        assertEquals(0, steps.get());
        assertEquals(0, captures.get());
        assertEquals(1, restores.get());
    }

    @Test
    void stepBackwardFramesHandlesColdWarmColdMultiSegmentBatch() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicInteger postRestores = new AtomicInteger();
        reg.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "state"; }
            @Override public Integer capture() { return state.get(); }
            @Override public void restore(Integer snapshot) { state.set(snapshot); }
        });
        reg.registerPostRestoreCallback("post", postRestores::incrementAndGet);
        RewindController rc = new RewindController(
                reg, new InMemoryKeyframeStore(), new FakeInputSource(60), in -> {
                    state.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 10);
        for (int i = 0; i < 12; i++) rc.step();
        assertEquals(12, rc.currentFrame());

        // Cold segment [10..11] -> warm hit 10 -> cold segment [0..9] -> warm hit 8.
        postRestores.set(0);
        assertEquals(4, rc.stepBackwardFrames(4));
        assertEquals(8, rc.currentFrame());
        assertEquals(8, state.get());
        assertTrue(postRestores.get() >= 1);
    }

    @Test
    void stepBackwardFramesMidBatchPoisonedSecondSegmentCommitsLastSafeFrame() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        reg.register(new RewindSnapshottable<FadeManagerSnapshot>() {
            @Override public String key() { return "fademanager"; }
            @Override public FadeManagerSnapshot capture() {
                return fadeSnapshot(state.get(), state.get() == 9);
            }
            @Override public void restore(FadeManagerSnapshot snapshot) {
                state.set(snapshot.frameCount());
            }
        });
        RewindController rc = new RewindController(
                reg, new InMemoryKeyframeStore(), new FakeInputSource(60), in -> {
                    state.incrementAndGet();
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 10);
        for (int i = 0; i < 12; i++) rc.step();

        // Batch 12 -> 8 crosses safe frames 11 and 10, then hits poisoned cold frame 9.
        // Must clamp and restore pendingRestore (frame 10) cleanly.
        assertEquals(2, rc.stepBackwardFrames(4));
        assertEquals(10, rc.currentFrame());
        assertEquals(10, state.get());
        // Subsequent backward step must still clamp at 10 via cached poisoned frame 9.
        assertEquals(0, rc.stepBackwardFrames(2));
        assertEquals(10, rc.currentFrame());
        assertEquals(10, state.get());
    }

    @Test
    void stepBackwardFramesExceptionInSecondColdExpansionRollsBackToOriginalFrame() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicBoolean failSecondSegment = new AtomicBoolean(false);
        List<Integer> primedFrames = new ArrayList<>();
        RewindSeekAwareEngineStepper stepper = new RewindSeekAwareEngineStepper() {
            @Override public void restoreToFrame(int frame, Bk2FrameInput inputAtFrame) {
                primedFrames.add(frame);
            }
            @Override public com.openggf.LevelFrameResult step(Bk2FrameInput in) {
                if (failSecondSegment.get() && in.frameIndex() <= 9) {
                    throw new RuntimeException("second segment failure");
                }
                state.incrementAndGet();
                return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
            }
        };
        reg.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "state"; }
            @Override public Integer capture() { return state.get(); }
            @Override public void restore(Integer snapshot) { state.set(snapshot); }
        });
        RewindController rc = new RewindController(
                reg, new InMemoryKeyframeStore(), new FakeInputSource(60), stepper, 10);
        for (int i = 0; i < 12; i++) rc.step();
        assertEquals(12, state.get());

        failSecondSegment.set(true);
        primedFrames.clear();
        RuntimeException thrown = assertThrows(RuntimeException.class, () -> rc.stepBackwardFrames(4));
        assertEquals("second segment failure", thrown.getMessage());
        assertEquals(12, rc.currentFrame(), "failed second cold expansion must keep originalFrame");
        assertEquals(12, state.get(), "rollback must restore originalFrame state, not intermediate segment state");
        assertEquals(12, primedFrames.getLast(), "rollback must re-prime stepper at originalFrame");
    }

    @Test
    void stepBackwardFramesStopsImmediatelyWhenStopConditionFiresAfterColdStep() {
        RewindRegistry reg = new RewindRegistry();
        AtomicInteger state = new AtomicInteger();
        AtomicBoolean boundaryDeferred = new AtomicBoolean(false);
        AtomicInteger replayTicks = new AtomicInteger();
        reg.register(new RewindSnapshottable<Integer>() {
            @Override public String key() { return "state"; }
            @Override public Integer capture() { return state.get(); }
            @Override public void restore(Integer snapshot) { state.set(snapshot); }
        });
        AtomicBoolean duringRewind = new AtomicBoolean(false);
        RewindController rc = new RewindController(
                reg, new InMemoryKeyframeStore(), new FakeInputSource(60), in -> {
                    state.incrementAndGet();
                    if (duringRewind.get()) {
                        replayTicks.incrementAndGet();
                        if (in.frameIndex() == 11) {
                            boundaryDeferred.set(true);
                        }
                    }
                    return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
                }, 10);
        for (int i = 0; i < 12; i++) rc.step();

        duringRewind.set(true);
        // Step 1 expands [10..11] and triggers boundaryDeferred on tick 11.
        // Batch must stop immediately at frame 11 without expanding [0..9].
        int completed = rc.stepBackwardFrames(4, boundaryDeferred::get);
        assertEquals(1, completed);
        assertEquals(11, rc.currentFrame());
        assertEquals(11, state.get());
        assertEquals(1, replayTicks.get(), "stop condition must prevent expanding the earlier segment");
    }

    private static class FakeInputSource implements InputSource {
        private final int count;

        FakeInputSource(int count) {
            this.count = count;
        }

        @Override
        public int frameCount() {
            return count;
        }

        @Override
        public Bk2FrameInput read(int frame) {
            return new Bk2FrameInput(frame, 0, 0, false, "fake");
        }
    }

    private static final class SeekAwareStepper implements RewindSeekAwareEngineStepper {
        int restoredFrame = -1;
        int restoredInputFrame = -1;
        int firstRestoredFrame = -1;
        int firstRestoredInputFrame = -1;
        final List<Integer> steppedFrames = new ArrayList<>();

        @Override
        public void restoreToFrame(int frame, Bk2FrameInput inputAtFrame) {
            if (firstRestoredFrame < 0) {
                firstRestoredFrame = frame;
                firstRestoredInputFrame = inputAtFrame.frameIndex();
            }
            restoredFrame = frame;
            restoredInputFrame = inputAtFrame.frameIndex();
        }

        @Override
        public com.openggf.LevelFrameResult step(Bk2FrameInput inputs) {
            steppedFrames.add(inputs.frameIndex());
            return com.openggf.LevelFrameResult.GAMEPLAY_FRAME;
        }
    }

    private static final class CountingKeyframeStore implements KeyframeStore {
        private final InMemoryKeyframeStore delegate = new InMemoryKeyframeStore();
        private final AtomicInteger floorLookups = new AtomicInteger();

        @Override public void put(int frame, CompositeSnapshot snapshot) { delegate.put(frame, snapshot); }
        @Override public Optional<Entry> latestAtOrBefore(int frame) {
            floorLookups.incrementAndGet();
            return delegate.latestAtOrBefore(frame);
        }
        @Override public int earliestFrame() { return delegate.earliestFrame(); }
        @Override public void clear() { delegate.clear(); }
        @Override public void discardAfter(int frame) { delegate.discardAfter(frame); }
        @Override public void discardBefore(int frame) { delegate.discardBefore(frame); }
    }

    private static FadeManagerSnapshot fadeSnapshot(int frame, boolean poisoned) {
        return new FadeManagerSnapshot(
                poisoned ? FadeManager.FadeState.FADING_TO_BLACK : FadeManager.FadeState.NONE,
                frame, 0, 0, 0, 0, FadeManager.FadeType.BLACK,
                0, 0, 1, 1, 1, false, poisoned);
    }
}
