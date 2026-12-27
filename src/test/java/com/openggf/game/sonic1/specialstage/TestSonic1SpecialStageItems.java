package com.openggf.game.sonic1.specialstage;

import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;

import static com.openggf.game.sonic1.constants.Sonic1Constants.SS_BLOCK_SIZE_PX;
import static com.openggf.game.sonic1.constants.Sonic1Constants.SS_LAYOUT_STRIDE;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1SpecialStageItems {
    private final Sonic1SpecialStageManager maze = new Sonic1SpecialStageManager();

    @BeforeEach
    void startMaze() throws Exception {
        GameServices.graphics().initHeadless();
        maze.initialize(0);
        int hold = maze.captureRewindSnapshot().startupHoldTicksRemaining;
        for (int i = 0; i < hold; i++) maze.update();
    }

    /** Put an item under Sonic with the first slots occupied by ring sparkles elsewhere. */
    private int touch(int item, int busy) {
        var state = maze.captureRewindSnapshot();
        int x = ((int) (state.sonicPosX >> 16) + 0x20) / SS_BLOCK_SIZE_PX;
        int y = ((int) (state.sonicPosY >> 16) + 0x50) / SS_BLOCK_SIZE_PX;
        int cell = y * SS_LAYOUT_STRIDE + x;
        Arrays.fill(state.layout, (byte) 0);
        state.layout[cell] = (byte) item;
        for (int i = 0; i < Math.min(busy, state.ssAnimBuffer.length); i++) {
            state.ssAnimBuffer[i] = new int[] {1, 6, 0, i};
        }
        maze.restoreRewindSnapshot(state);
        maze.update();
        return cell;
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 31})
    void emeraldInNinthOrLastSlotStillEndsTheStage(int busy) {
        int cell = touch(0x3B, busy);
        assertTrue(maze.isEmeraldCollected());
        assertEquals(0x46, maze.captureRewindSnapshot().layout[cell]);
        for (int i = 0; i < 24; i++) maze.update();
        assertTrue(maze.captureComparisonState().exitTriggered());
    }

    @Test
    void fullQueuePaysForTheRingButLeavesItInPlace() {
        int cell = touch(0x3A, 32);
        assertEquals(1, maze.getRingsCollected());
        assertEquals(0x3A, maze.captureRewindSnapshot().layout[cell]);
    }

    @Test
    void emptySpaceBreaksTheSequenceBetweenAGhostAndItsSwitch() {
        touch(0x41, 0);
        assertEquals(1, maze.captureRewindSnapshot().ghostState);
        touch(0, 0);
        touch(0x4A, 0);
        assertEquals(0, maze.captureRewindSnapshot().ghostState);
    }
}
