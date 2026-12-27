package com.openggf.game.sonic3k.specialstage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TestTailsDelay {
    @Test
    void holdingJumpThroughRewindDoesNotCreateAnotherPress() {
        var ai = new Sonic3kSpecialStageTailsAI();
        ai.initialize();
        assertEquals(0x10, ai.update(0, 0, 0x10));
        var held = ai.captureRewindSnapshot();
        ai.update(0, 0, 0);
        ai.restoreRewindSnapshot(held);
        assertEquals(0, ai.update(0, 0, 0x10));
        assertEquals(0x20, ai.update(0, 0, 0x30));
    }

    @Test
    void followerTestsThePreviousJumpByteAndSkipsSpringJumps() {
        var ai = new Sonic3kSpecialStageTailsAI();
        ai.initialize();
        for (int tick = 0; tick < 4; tick++) {
            assertEquals(0, ai.update(0, 0x80, 0));
        }
        assertEquals(0x70, ai.update(0, 0x80, 0));
        ai.initialize();
        for (int tick = 0; tick < 6; tick++) {
            assertEquals(0, ai.update(0, 0x81, 0));
        }
    }

    @Test
    void delayedSpringSurvivesRewindAndExpiresAfterOneTick() {
        var ai = new Sonic3kSpecialStageTailsAI();
        ai.initialize();
        ai.sampleCell(Sonic3kSpecialStageConstants.CELL_SPRING);
        ai.sampleCell(0);
        var pending = ai.captureRewindSnapshot();
        ai.initialize();
        ai.restoreRewindSnapshot(pending);
        ai.sampleCell(0);
        assertFalse(ai.shouldAutoSpringJump());
        ai.sampleCell(0);
        assertTrue(ai.shouldAutoSpringJump());
        ai.sampleCell(0);
        assertFalse(ai.shouldAutoSpringJump());
    }

    @Test
    void manualControlStillUsesTheCellSampledThreeTicksEarlier() throws Exception {
        var manager = new Sonic3kSpecialStageManager();
        for (String name : new String[]{"initialized", "stagePalettesUploaded", "tailsEnabled"}) {
            var field = Sonic3kSpecialStageManager.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setBoolean(manager, true);
        }
        manager.getBanner().initialize();
        manager.getPlayer().initialize(0, 0x1000, 0x1000, false);
        manager.handlePlayer2Input(1, 1);
        manager.getGrid().setCell(16, 16, Sonic3kSpecialStageConstants.CELL_SPRING);
        manager.update();
        manager.getGrid().setCell(16, 16, 0);
        manager.update();
        manager.update();
        assertEquals(0, manager.getTailsJumpHeight());
        manager.update();
        assertNotEquals(0, manager.getTailsJumpHeight());
    }
}
