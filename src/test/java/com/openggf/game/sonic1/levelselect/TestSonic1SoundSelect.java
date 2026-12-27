package com.openggf.game.sonic1.levelselect;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestSonic1SoundSelect {
    @Test
    void wrapsAtSignpostAndReachesJumpPastTheUnusedIds() {
        var menu = new Sonic1LevelSelectManager();
        menu.initializeFromTitleScreen();
        var input = new InputHandler();
        press(menu, input, AbstractPlayableSprite.INPUT_UP);
        press(menu, input, AbstractPlayableSprite.INPUT_LEFT);
        assertEquals(0x4F, menu.getSoundTestValue());
        press(menu, input, AbstractPlayableSprite.INPUT_RIGHT);
        assertEquals(0, menu.getSoundTestValue());
        for (int step = 0; step < 32; step++) {
            press(menu, input, AbstractPlayableSprite.INPUT_RIGHT);
        }
        assertEquals(0x20, menu.getSoundTestValue());
    }

    private static void press(Sonic1LevelSelectManager menu, InputHandler input, int direction) {
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, 0, 0, false, false), PlayerInputState.neutral()));
        menu.update(input);
        input.setLogicalOverride(LogicalInputSnapshot.neutral());
        menu.update(input);
    }
}
