package com.openggf.game.soniccd;

import com.openggf.game.internal.CdStageLoadInterruptCountAdmission;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.level.objects.ObjectManager;

import java.util.function.Supplier;

/**
 * The one owner of {@code levelVIntCounter}'s value when a stage starts ({@code Main CPU Variables.inc:155}; the
 * engine's copy is the object clock, {@link ObjectManager#getVblaCounter()}, which every V-INT advances as
 * {@code VInt_Done}'s {@code addq.l #1,levelVIntCounter} does, Level/Main.asm:711-712, lag V-INTs included).
 *
 * <p>Native: {@code LevelStart}'s {@code .ClearFlowers} clears the clock (Level/Main.asm:178-184).
 * Production accounts for the ordinary graphics and palette-fade waits, then
 * {@link CdFirstMainLoopIteration} services the first $08. The live profile's measurement from the
 * clear to that service also includes routine-zero interrupts during synchronous initialization.
 * Its remainder after the ordinary waits is the live estimate of those interrupts.
 *
 * <p>Trace replay: the hardware-relative initial base of the cross-game timing contract
 * (docs/architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md section 4), the same seed
 * the other games take in {@code TraceReplaySessionBootstrap}: the counter before the V-INT that produced row 0.
 * Sonic CD's load runs that V-INT and iteration 1's object pass itself ({@link CdFirstMainLoopIteration}), so the
 * replay installs the base before the load ({@link #seedNextStageForReplay}); the next load consumes it once and
 * submits nothing, whatever the load-time setting. Nothing here reads trace data.
 */
public final class CdLevelVIntCounter implements com.openggf.game.internal.LevelLoadSetsVIntCounter {
    /** A replay's seed for the next stage load only; {@code null} when production decides. */
    private Integer pendingReplaySeed;
    private CdStageLoadInterruptCountAdmission stageLoadCounts;

    public void installStageLoadInterruptCountAdmission(CdStageLoadInterruptCountAdmission admission) {
        if (stageLoadCounts != null && admission != null) {
            throw new IllegalStateException("The stage-load count port is already installed");
        }
        stageLoadCounts = admission;
    }

    /** Establish the new clock at the cutoff just before the production first $08. */
    void establishAtStageStart(ObjectManager objects, HardwareTimingService timing,
                               Supplier<CdLoadTiming.StageInitialization> load) {
        if (stageLoadCounts != null && objects == null) {
            throw new IllegalStateException("Recorded stage-load count requires the production object clock");
        }
        int beforeGameplay;
        if (pendingReplaySeed != null) {
            if (stageLoadCounts != null) {
                throw new IllegalStateException("A stage load cannot use both a standalone seed and a recorded count");
            }
            beforeGameplay = pendingReplaySeed;
            pendingReplaySeed = null;
        } else {
            var initialization = load.get();
            beforeGameplay = 0;
            if (initialization != null) {
                int routineZero = routineZeroServices(initialization, timing);
                beforeGameplay = Math.addExact(initialization.ordinaryVIntsBeforeGameplay(), routineZero);
            } else if (stageLoadCounts != null) {
                throw new IllegalStateException("Recorded stage-load count requires an independently verified program");
            }
        }
        if (objects != null) objects.initVblaCounter(beforeGameplay);
    }

    private int routineZeroServices(CdLoadTiming.StageInitialization initialization, HardwareTimingService timing) {
        if (stageLoadCounts != null) {
            return stageLoadCounts.admitStageLoadInterruptCount(initialization.program().fingerprint());
        }
        int measured = timing == null ? 0 : CdLoadTiming.vintsUntilReady(timing, initialization.submission());
        return initialization.routineZeroEstimate(measured);
    }

    /**
     * Section 4's seed, once, before the stage load a trace replay starts with: the counter before the V-INT that
     * produced row 0 ({@code TraceReplaySessionBootstrap.vblankCounterBeforeRowZero}).
     */
    void seedNextStageForReplay(int counterBeforeRowZero) {
        if (counterBeforeRowZero < 0) {
            throw new IllegalArgumentException("levelVIntCounter before row 0 is negative: " + counterBeforeRowZero);
        }
        pendingReplaySeed = counterBeforeRowZero;
    }
}
