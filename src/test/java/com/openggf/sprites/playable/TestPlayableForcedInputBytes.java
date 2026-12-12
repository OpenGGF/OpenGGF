package com.openggf.sprites.playable;

import com.openggf.game.GameModuleRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The forced logical word keeps separate held and pressed bytes
 * (Ctrl_*_held_logical / Ctrl_*_pressed_logical). Scripted writers such as
 * loc_86334 (sonic3k.asm:181382-181396) hold A without pressing it, so the
 * helpers must not fall back to the public setter, which writes pressed = held.
 * Runs on a real sprite: a Mockito mock stubs that setter and cannot show it.
 */
class TestPlayableForcedInputBytes {

    @BeforeEach
    void setUp() {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        TestEnvironment.configureGameModuleFixture(GameModuleRegistry.getCurrent());
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void setForcedInputMasksKeepsAHeldButUnpressed() {
        var sprite = new TestablePlayableSprite("sonic", (short) 0, (short) 0);

        PlayableSpriteInternalAccess.setForcedInputMasks(sprite, INPUT_RIGHT | INPUT_JUMP, INPUT_RIGHT);

        assertEquals(INPUT_RIGHT | INPUT_JUMP, sprite.getForcedInputMask());
        assertEquals(INPUT_RIGHT, PlayableSpriteInternalAccess.forcedPressedMask(sprite));
    }

    @Test
    void writeScriptedLogicalInputWithoutJumpPressCarriesNoPressedJump() {
        var sprite = new TestablePlayableSprite("sonic", (short) 0, (short) 0);

        PlayableSpriteInternalAccess.writeScriptedLogicalInput(sprite, INPUT_LEFT | INPUT_JUMP, false);

        assertEquals(INPUT_LEFT | INPUT_JUMP, sprite.getForcedInputMask());
        assertEquals(0, PlayableSpriteInternalAccess.forcedPressedMask(sprite));
    }

    @Test
    void takeAndRestoreRoundTripBothBytes() {
        var sprite = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        PlayableSpriteInternalAccess.setForcedInputMasks(sprite, INPUT_RIGHT | INPUT_JUMP, INPUT_RIGHT);

        int packed = PlayableSpriteInternalAccess.takeForcedInput(sprite);
        assertEquals(0, sprite.getForcedInputMask());
        assertEquals(0, PlayableSpriteInternalAccess.forcedPressedMask(sprite));

        PlayableSpriteInternalAccess.restoreForcedInput(sprite, packed);
        assertEquals(INPUT_RIGHT | INPUT_JUMP, sprite.getForcedInputMask());
        assertEquals(INPUT_RIGHT, PlayableSpriteInternalAccess.forcedPressedMask(sprite));
    }
}
