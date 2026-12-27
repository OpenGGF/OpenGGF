package com.openggf;

import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.game.GameMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.openggf.control.PhysicalGamepad.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

class TestViewToMasterTitle {
    private final boolean[] first = new boolean[BUTTON_DPAD_LEFT + 1];
    private final boolean[] second = new boolean[first.length];
    private final float[] axes = {0, 0, 0, 0, -1, -1};
    private final InputHandler input = new InputHandler(InputBindingFactory.standaloneSupplier(),
            () -> List.of(GamepadStateSource.DeviceState.connected(1, "Xbox", first, axes),
                    GamepadStateSource.DeviceState.connected(2, "DualSense", second, 0, 0)));
    private boolean blocked;
    private int returns;
    private final EscapeToMasterTitleController controller =
            new EscapeToMasterTitleController(() -> blocked, () -> returns++);

    private void tick(GameMode mode, int count) {
        for (int i = 0; i < count; i++) {
            input.refreshLogicalSnapshot();
            controller.update(mode, input);
            input.update();
        }
    }

    @Test
    void secondaryPadUsesItsOwnPromptAndTheSameFadeGate() {
        second[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 30);
        assertEquals(0.5, controller.progress());
        assertEquals("Share", controller.key());
        blocked = true;
        tick(GameMode.TITLE_CARD, 31);
        assertEquals(0, returns);
        blocked = false;
        tick(GameMode.TITLE_CARD, 20);
        assertEquals(1, returns);
        assertEquals(1, controller.progress());
    }

    @Test
    void aTapIsQuietAndBothKindsOfModInputStillSeeThePress() {
        tick(GameMode.MOD_SCENE, 1);
        first[BUTTON_BACK] = true;
        input.refreshLogicalSnapshot();
        controller.update(GameMode.MOD_SCENE, input);
        assertTrue(input.isGamepadBackButtonPressed());
        var physical = input.capturePhysicalInput();
        assertTrue(physical.buttonDown(1, BUTTON_BACK));
        assertTrue(physical.events().stream().anyMatch(event -> event.code() == BUTTON_BACK && event.pressed()));
        input.update();
        first[BUTTON_BACK] = false;
        tick(GameMode.MOD_SCENE, 1);
        assertFalse(controller.visible());
        assertEquals(0, returns);
    }

    @Test
    void evenAShortChordBetweenTicksCancelsUntilRelease() {
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 59);
        assertTrue(controller.visible());
        assertEquals("View", controller.key());
        first[BUTTON_RIGHT_THUMB] = true;
        input.pollPhysicalGamepads();
        first[BUTTON_RIGHT_THUMB] = false;
        input.pollPhysicalGamepads();
        tick(GameMode.LEVEL, 65);
        assertFalse(controller.visible());
        assertEquals(0, returns);
        first[BUTTON_BACK] = false;
        tick(GameMode.LEVEL, 1);
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 59);
        assertEquals(0, returns);
        tick(GameMode.LEVEL, 1);
        assertEquals(1, returns);
    }

    @Test
    void aChordOnOnePadCannotMaskAnotherPadsHoldOrRearmOnHandoff() {
        first[BUTTON_BACK] = true;
        first[BUTTON_A] = true;
        tick(GameMode.LEVEL, 1);
        first[BUTTON_A] = false;
        second[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 30);
        assertEquals("Share", controller.key());
        assertEquals(0.5, controller.progress());
        second[BUTTON_BACK] = false;
        tick(GameMode.LEVEL, 65);
        assertEquals(0, returns);
        assertFalse(controller.visible());
    }

    @Test
    void buttonsOrTriggersHeldFirstAlsoCancel() {
        for (int button = 0; button <= BUTTON_DPAD_LEFT; button++) {
            if (button == BUTTON_BACK) continue;
            first[button] = true;
            first[BUTTON_BACK] = true;
            tick(GameMode.LEVEL, 1);
            first[button] = false;
            tick(GameMode.LEVEL, 60);
            first[BUTTON_BACK] = false;
            tick(GameMode.LEVEL, 1);
            assertEquals(0, returns, "button " + button);
        }
        axes[AXIS_RIGHT_TRIGGER] = 1;
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 1);
        axes[AXIS_RIGHT_TRIGGER] = -1;
        tick(GameMode.LEVEL, 60);
        assertEquals(0, returns);
    }

    @Test
    void noProgressCarriesBetweenDevicesOrIntoEscape() {
        first[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 40);
        first[BUTTON_BACK] = false;
        second[BUTTON_BACK] = true;
        tick(GameMode.LEVEL, 40);
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        tick(GameMode.LEVEL, 40);
        assertEquals("Esc", controller.key());
        assertEquals(0, returns);
        tick(GameMode.LEVEL, 20);
        assertEquals(1, returns);
    }

    @Test
    void excludedModesAndSuppressedPadsCannotRunTheHold() {
        first[BUTTON_BACK] = true;
        for (var mode : List.of(GameMode.LEGAL_DISCLAIMER, GameMode.EDITOR, GameMode.MASTER_TITLE_SCREEN)) {
            tick(mode, 61);
            assertFalse(controller.visible());
        }
        InputHandlerInternalAccess.suppressGamepad(input, true);
        tick(GameMode.LEVEL, 61);
        assertEquals(0, returns);
    }
}
