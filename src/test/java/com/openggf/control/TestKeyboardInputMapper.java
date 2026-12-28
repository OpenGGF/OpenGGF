package com.openggf.control;

import com.openggf.tests.TestTempFiles;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Y;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Z;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_B;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;

class TestKeyboardInputMapper {

    @Test
    void mapsConfiguredPlayerOneDirectionsActionsAndStart() throws IOException {
        SonicConfigurationService config = newConfig();
        config.setConfigValue(SonicConfiguration.P1_A, "SPACE");
        config.setConfigValue(SonicConfiguration.P1_B, "A");
        config.setConfigValue(SonicConfiguration.P1_C, "B");
        config.setConfigValue(SonicConfiguration.START, "BACKSPACE");
        InputHandler handler = new InputHandler(InputBindingFactory.supplier(config));
        handler.handleKeyEvent(GLFW_KEY_RIGHT, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_SPACE, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_A, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_B, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_BACKSPACE, GLFW_PRESS);

        PlayerInputState p1 = new KeyboardInputMapper().mapPlayer1(handler, InputBindingFactory.fromConfig(config));

        int expectedHeld = AbstractPlayableSprite.INPUT_RIGHT | AbstractPlayableSprite.INPUT_JUMP;
        int expectedActions = InputActionMasks.ACTION_A | InputActionMasks.ACTION_B | InputActionMasks.ACTION_C;
        assertEquals(expectedHeld, p1.heldMask() & expectedHeld);
        assertEquals(expectedHeld, p1.pressedMask() & expectedHeld);
        assertEquals(expectedActions, p1.actionHeldMask() & expectedActions);
        assertEquals(expectedActions, p1.actionPressedMask() & expectedActions);
        assertTrue(p1.startHeld());
        assertTrue(p1.startPressed());
    }

    @Test
    void unboundKeyboardActionsStayNeutral() throws IOException {
        SonicConfigurationService config = newConfig();
        config.setConfigValue(SonicConfiguration.P1_B, "");
        config.setConfigValue(SonicConfiguration.P1_C, "");
        InputHandler handler = new InputHandler(InputBindingFactory.supplier(config));
        handler.handleKeyEvent(GLFW_KEY_A, GLFW_PRESS);

        PlayerInputState p1 = new KeyboardInputMapper().mapPlayer1(handler, InputBindingFactory.fromConfig(config));

        assertEquals(0, p1.actionHeldMask() & (InputActionMasks.ACTION_B | InputActionMasks.ACTION_C));
        assertEquals(0, p1.actionPressedMask() & (InputActionMasks.ACTION_B | InputActionMasks.ACTION_C));
    }

    @Test
    void bothPlayersCanBindExtraKeysLiveAndTextCaptureSuppressesThem() throws IOException {
        var config = newConfig();
        var input = new InputHandler(InputBindingFactory.supplier(config));
        for (int player : new int[]{0, 1}) {
            for (var button : new ButtonPrompts.Button[]{ButtonPrompts.Button.X, ButtonPrompts.Button.Y,
                    ButtonPrompts.Button.Z}) {
                assertTrue(ButtonPrompts.label(input, player, button).isEmpty());
            }
        }
        config.setConfigValue(SonicConfiguration.P1_X, "X");
        config.setConfigValue(SonicConfiguration.P1_Y, "Y");
        config.setConfigValue(SonicConfiguration.P1_Z, "Z");
        config.setConfigValue(SonicConfiguration.P2_X, "Z");
        config.setConfigValue(SonicConfiguration.P2_Y, "X");
        config.setConfigValue(SonicConfiguration.P2_Z, "Y");
        input.refreshLogicalSnapshot();
        input.update();
        for (int key : new int[]{GLFW_KEY_X, GLFW_KEY_Y, GLFW_KEY_Z}) {
            input.handleKeyEvent(key, GLFW_PRESS);
            input.refreshLogicalSnapshot();
            int index = key - GLFW_KEY_X;
            assertEquals(InputActionMasks.ACTION_X << index, input.logical().player1().actionPressedMask());
            assertEquals(InputActionMasks.ACTION_X << ((index + 1) % 3), input.logical().player2().actionPressedMask());
            input.update();
        }
        assertEquals("Z", ButtonPrompts.label(input, 1, ButtonPrompts.Button.X).orElseThrow());
        assertEquals("Y", ButtonPrompts.label(input, 0, ButtonPrompts.Button.Y).orElseThrow());
        assertEquals(InputActionMasks.ACTION_XYZ, input.logical().player1().actionHeldMask());
        assertEquals(InputActionMasks.ACTION_XYZ, input.logical().player2().actionHeldMask());
        input.captureKeyboardText();
        input.refreshLogicalSnapshot();
        assertEquals(0, input.logical().player1().actionHeldMask() | input.logical().player2().actionHeldMask());
    }

    @Test
    void mapsConfiguredPlayerTwoActionAndStart() throws IOException {
        SonicConfigurationService config = newConfig();
        config.setConfigValue(SonicConfiguration.P2_A, "RIGHT_SHIFT");
        config.setConfigValue(SonicConfiguration.P2_START, "RIGHT_CONTROL");
        InputHandler handler = new InputHandler(InputBindingFactory.supplier(config));
        handler.handleKeyEvent(GLFW_KEY_RIGHT_SHIFT, GLFW_PRESS);
        handler.handleKeyEvent(GLFW_KEY_RIGHT_CONTROL, GLFW_PRESS);

        PlayerInputState p2 = new KeyboardInputMapper().mapPlayer2(handler, InputBindingFactory.fromConfig(config));

        assertEquals(InputActionMasks.ACTION_A, p2.actionHeldMask() & InputActionMasks.ACTION_A);
        assertEquals(InputActionMasks.ACTION_A, p2.actionPressedMask() & InputActionMasks.ACTION_A);
        assertTrue(p2.startHeld());
        assertTrue(p2.startPressed());
    }

    private static SonicConfigurationService newConfig() throws IOException {
        return SonicConfigurationService.createStandalone(TestTempFiles.createTempDirectory("keyboard-input-mapper"));
    }
}
