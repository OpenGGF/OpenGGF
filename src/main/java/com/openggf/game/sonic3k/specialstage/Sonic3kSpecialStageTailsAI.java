package com.openggf.game.sonic3k.specialstage;

import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;

/** Blue Spheres follower input (sub_937C) and delayed spring cells (sub_9402). */
public class Sonic3kSpecialStageTailsAI {

    /** Position delay buffer (circular, 256 entries of 4 bytes each). */
    private final int[] posTableInput = new int[256];   // P1 held buttons
    private final int[] posTableJump = new int[256];    // P1 jumping state
    private int posTableIndex;

    /** Tails CPU idle timer. */
    private int cpuIdleTimer;

    /** Previous physical poll for P2 button edges, including entry fades. */
    private int lastP2Input;
    private int recentCells;

    public void initialize() {
        java.util.Arrays.fill(posTableInput, 0);
        java.util.Arrays.fill(posTableJump, 0);
        posTableIndex = 0;
        cpuIdleTimer = 0;
        lastP2Input = 0;
        recentCells = 0;
    }

    void pollDuringFade(int heldButtons) {
        lastP2Input = heldButtons;
    }

    /** sub_9402 samples the cell after P1 collision, before testing the jump buttons. */
    void sampleCell(int cell) {
        recentCells = (recentCells << 8) | (cell & 0xFF);
    }

    public boolean shouldAutoSpringJump() {
        return (recentCells >>> 24) == CELL_SPRING;
    }

    /** sub_937C reads held buttons for the idle timeout and pressed buttons for the jump. */
    public int update(int p1HeldButtons, int p1Jumping, int p2HeldButtons) {
        int pressed = p2HeldButtons & ~lastP2Input;
        lastP2Input = p2HeldButtons;
        posTableInput[posTableIndex & 0xFF] = p1HeldButtons;
        posTableJump[posTableIndex & 0xFF] = p1Jumping;
        posTableIndex = (posTableIndex + 1) & 0xFF;

        // Check if P2 is actively pressing buttons
        int p2Movement = p2HeldButtons & 0x7F; // Up/Down/Left/Right/A/B/C
        if (p2Movement != 0) {
            cpuIdleTimer = TAILS_CPU_IDLE_TIMEOUT;
        }

        // If P2 is active (timer > 0), use P2 controller directly
        if (cpuIdleTimer > 0) {
            cpuIdleTimer--;
            return pressed;
        }

        // loc_93B6 excludes spring jumps at the delayed slot, then tests the
        // previous slot's sign bit. The fourth update after launch is eligible.
        int delayedIndex = (posTableIndex - TAILS_POS_DELAY) & 0xFF;
        int previous = (delayedIndex - 1) & 0xFF;
        return posTableJump[delayedIndex] != 0x81 && (posTableJump[previous] & 0x80) != 0 ? 0x70 : 0;
    }

    Sonic3kSpecialStageSnapshot.TailsAiSnapshot captureRewindSnapshot() {
        return new Sonic3kSpecialStageSnapshot.TailsAiSnapshot(
                posTableInput, posTableJump, posTableIndex, cpuIdleTimer, lastP2Input, recentCells);
    }

    void restoreRewindSnapshot(Sonic3kSpecialStageSnapshot.TailsAiSnapshot snapshot) {
        Sonic3kSpecialStageSnapshot.copyInto(snapshot.posTableInput(), posTableInput);
        Sonic3kSpecialStageSnapshot.copyInto(snapshot.posTableJump(), posTableJump);
        posTableIndex = snapshot.posTableIndex();
        cpuIdleTimer = snapshot.cpuIdleTimer();
        lastP2Input = snapshot.lastP2Input();
        recentCells = snapshot.recentCells();
    }
}
