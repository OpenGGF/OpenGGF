package com.openggf.trace.replay;

import com.openggf.game.GameServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.trace.EngineDiagnostics;
import com.openggf.trace.FrameComparison;
import com.openggf.trace.ToleranceConfig;
import com.openggf.trace.TraceBinder;
import com.openggf.trace.TraceCharacterState;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;
import com.openggf.trace.TraceReplayBootstrap;

/** Shared comparison-only policy for completed Sonic CD level samples. */
public final class CdStageTraceComparison {
    private CdStageTraceComparison() { }

    /**
     * The native state this engine row is compared with, for every field.
     */
    public static TraceFrame expected(TraceData trace, CdStageReplaySession.Row row) {
        return trace.getFrame(row.comparisonIndex());
    }

    /** Compares a completed main-loop pass, retaining both physical and expected row identities. */
    public static FrameComparison compareRow(TraceBinder binder, TraceData trace, CdStageReplaySession.Row row,
                                             AbstractPlayableSprite sonic) {
        if (!TraceReplayBootstrap.shouldCompareGameplayStateForReplay(row.phase())) return null;
        var result = compare(binder, expected(trace, row), sonic);
        return new FrameComparison(row.raw().frame(), result.fields(),
                "raw_row=%d expected_row=%d bk2_frame=%d raw_input=0x%04X %s".formatted(
                        row.index(), row.comparisonIndex(), row.input().frameIndex(), row.raw().input(),
                        result.romDiagnostics()),
                result.engineDiagnostics());
    }

    /**
     * The one sampling rule of the Sonic CD replay comparisons: the native row that holds row {@code row}'s level
     * frame completed is the last row with its {@code levelFrames} -- {@code row} itself unless the rows after it
     * repeat the counter (V-blank-only rows). The engine steps whole level frames, so every compared object and
     * field of an engine row is taken from that row. Fields the V-INT itself advances (its counter, the time-warp
     * timer, Tidal Tempest's water) are not level-frame state and are compared on their own row.
     *
     * <p>Why (LAG lane census, {@code tools/soniccd/lag_census.py} over 70 fixtures, 28 full-act routes and 40 boss
     * movies, joined with {@code tools/soniccd/lag_native_probe.cs}, which reads the 68K PC/SR and
     * {@code Level_MainLoop}'s stack slot at every recorder sample): the recorder reads RAM just before each V-INT,
     * so an ordinary row is a finished pass waiting in {@code VSync}. A repeated counter has three causes. (1) The
     * pass overran: VInterrupt (Level/Main.asm:681-686) found {@code vintRoutine} 0 and took VInt_Lag
     * (Level/Main.asm:738-766), which reads no pads, so the recorder flags the frame as lag. All 5,939 such rows follow a sample taken inside
     * a main-loop call (DrawObjects 3,366, LevelScroll 1,008, RunObjects 875, ...), and no pass ran on past a second
     * frame. (2) Pattern load cues decoded in V-INT ({@code DecompPLCSlow}, Level/Main.asm:846) ran past the sample:
     * 1,980 rows, every one with the PLC queue busy and the pass already finished. (3) An object's own blocking
     * {@code VSync} loop (Wacky Workbench Eggman's palette fades, objects/r6/boss.asm:545-559, vintRoutine $12):
     * 4 x 22 rows; the pass resumes after it. In (1) and (3) the sampled row holds a half-finished pass; in (2) it is
     * already finished, so the later row is the same state. A sample inside a pass with no repeat after it happens
     * only in the pass's last call ({@code UpdateGlobalAnims}) or before its {@code levelFrames} increment (70 rows).
     * A row sampled in {@code VSync} is never moved, so a pass the game itself cut short (e.g. {@code PlaceBlock}
     * leaving {@code d7} = $00800000 for {@code RunObjects}' {@code dbf}) is compared as it is.
     */
    public static int completedRow(TraceData trace, int row) {
        int counter = trace.getFrame(row).gameplayFrameCounter();
        int end = row;
        while (end + 1 < trace.frameCount()) {
            TraceFrame next = trace.getFrame(end + 1);
            if (next.gameplayFrameCounter() != counter
                    || TraceReplayBootstrap.phaseForReplay(trace, trace.getFrame(end), next)
                    != TraceExecutionPhase.VBLANK_ONLY) {
                break;
            }
            end++;
        }
        return end;
    }

    /**
     * The first row of row {@code row}'s level frame: the row whose pass the following same-counter rows repeat
     * ({@link #completedRow}'s other end). A native event first seen on a plateau row (an object a later slot of
     * that pass created after the sample) belongs to the engine row that ran the pass.
     */
    public static int levelFrameStart(TraceData trace, int row) {
        int start = row;
        while (start > 0
                && trace.getFrame(start).gameplayFrameCounter() == trace.getFrame(start - 1).gameplayFrameCounter()
                && TraceReplayBootstrap.phaseForReplay(trace, trace.getFrame(start - 1), trace.getFrame(start))
                == TraceExecutionPhase.VBLANK_ONLY) {
            start--;
        }
        return start;
    }

    /** The binder every Sonic CD replay comparison uses (rings are not compared here). */
    public static TraceBinder binder() {
        return new TraceBinder(tolerances());
    }

    public static ToleranceConfig tolerances() {
        return ToleranceConfig.DEFAULT.withRingCountMode(ToleranceConfig.RingCountMode.DISABLED);
    }

    /** {@link #compare} with a native row standing in for the engine (the rule's own checks). */
    public static FrameComparison compareNative(TraceBinder binder, TraceFrame expected, TraceFrame actual) {
        EngineDiagnostics diag = new EngineDiagnostics(actual.routine(), -1, -1, actual.rings(), actual.statusByte(),
                actual.cameraX(), actual.cameraY(), -1, -1, -1, -1, "", actual.xSub(), actual.ySub(), -1, -1,
                actual.animationId(), actual.mappingFrame());
        return binder.compareFrame(expected, actual.x(), actual.y(), actual.xSpeed(), actual.ySpeed(), actual.gSpeed(),
                actual.angle(), actual.air(), actual.rolling(), actual.groundMode(), diag);
    }

    /**
     * The player's {@code oFlags} as the trace records it: the shared status booleans plus the CD player's own bits
     * ({@link com.openggf.game.soniccd.player.CdPlayerObjectFlags}, bit 7).
     */
    public static int statusByte(AbstractPlayableSprite sonic) {
        return TraceCharacterState.statusByteFromSprite(sonic)
                | com.openggf.game.soniccd.player.CdPlayerObjectFlags.statusBits(sonic);
    }

    public static FrameComparison compare(TraceBinder binder, TraceFrame expected, AbstractPlayableSprite sonic) {
        int camX = GameServices.camera().getX() & 0xFFFF;
        int camY = GameServices.camera().getY() & 0xFFFF;
        EngineDiagnostics diag = new EngineDiagnostics(
                TraceCharacterState.routineFromSprite(sonic), -1, -1, sonic.getRingCount(),
                statusByte(sonic), camX, camY, -1, -1, -1, -1,
                String.format("anim=%02X frame=%02X g=%04X", sonic.getAnimationId() & 0xFF,
                        sonic.getMappingFrame() & 0xFF, sonic.getGSpeed() & 0xFFFF),
                sonic.getXSubpixelRaw(), sonic.getYSubpixelRaw(), -1, -1,
                sonic.getAnimationId() & 0xFF, sonic.getMappingFrame() & 0xFF);
        return binder.compareFrame(expected, sonic.getCentreX(), sonic.getCentreY(),
                sonic.getXSpeed(), sonic.getYSpeed(), sonic.getGSpeed(), sonic.getAngle(),
                sonic.getAir(), sonic.getRolling(), sonic.getGroundMode().ordinal(), diag);
    }

}
