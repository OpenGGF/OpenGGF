package com.openggf.game;

import org.junit.jupiter.api.Test;

import static com.openggf.game.TouchPauseMenu.Action.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TestTouchPauseMenu {
    @Test
    void resumesOpensSettingsAndLeavesImmediatelyWhenTheVisitCanSuspend() {
        var menu = new TouchPauseMenu();
        assertEquals(RESUME, menu.choose(0, true));
        assertEquals(SETTINGS, menu.choose(1, true));
        assertEquals(LEAVE, menu.choose(2, true));
    }

    @Test
    void requiresConfirmationBeforeLosingProgressAndBackReturnsToPause() {
        var menu = new TouchPauseMenu();
        assertEquals(NONE, menu.choose(2, false));
        assertEquals(NONE, menu.back());
        assertEquals(SETTINGS, menu.choose(1, false));
        assertEquals(NONE, menu.choose(2, false));
        assertEquals(NONE, menu.choose(0, false));
        assertEquals(NONE, menu.choose(2, false));
        assertEquals(LEAVE, menu.choose(1, false));
    }
}
