package com.openggf.control;

import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.platform.HostWindow;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_A;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_B;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_BACK;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_THUMB;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_X;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_Y;

class TestGamepadInputManager {

    @Test
    void mapsWestSouthEastFaceButtonsToMegaDriveActionsAndJump() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_X, GLFW_GAMEPAD_BUTTON_A, GLFW_GAMEPAD_BUTTON_B)));
        GamepadInputManager manager = new GamepadInputManager(source);

        PlayerInputState p1 = manager.poll(enabledBindings("auto", "none")).player1();

        int expectedActions = InputActionMasks.ACTION_A | InputActionMasks.ACTION_B | InputActionMasks.ACTION_C;
        assertEquals(expectedActions, p1.actionHeldMask());
        assertEquals(expectedActions, p1.actionPressedMask());
        assertTrue((p1.heldMask() & AbstractPlayableSprite.INPUT_JUMP) != 0);
        assertTrue((p1.pressedMask() & AbstractPlayableSprite.INPUT_JUMP) != 0);
    }

    @Test
    void extraButtonsFollowAssignedPadsWithoutFiringJumpStartOrHostShortcuts() {
        var source = new FakeGamepadStateSource();
        source.setDevices(
                GamepadStateSource.DeviceState.connected(0, "Xbox", buttons(GLFW_GAMEPAD_BUTTON_RIGHT_THUMB),
                        new float[]{0, 0, 0, 0, 0.51f, 0.5f}),
                GamepadStateSource.DeviceState.connected(1, "DualSense", buttons(),
                        new float[]{0, 0, 0, 0, -1, 1}));
        var manager = new GamepadInputManager(source);
        var both = enabledBindings("auto", "auto");
        var edge = manager.poll(both);
        assertEquals(InputActionMasks.ACTION_X | InputActionMasks.ACTION_Y, edge.player1().actionPressedMask());
        assertEquals(InputActionMasks.ACTION_Z, edge.player2().actionPressedMask());
        assertEquals(0, edge.player1().heldMask() | edge.player2().heldMask());
        assertFalse(edge.anyActionPressed() || edge.menuAccept() || edge.menuBack() || edge.menuStart());
        assertFalse(manager.isDebugModeTogglePressed() || manager.isFrameStepTogglePressed() || manager.isRewindHeld());
        var held = manager.poll(both);
        assertEquals(edge.player1().actionPressedMask(), held.player1().actionHeldMask());
        assertEquals(edge.player2().actionPressedMask(), held.player2().actionHeldMask());
        assertEquals(0, held.player1().actionPressedMask() | held.player2().actionPressedMask());
    }

    @Test
    void mapsDpadAndLeftStickDirectionsUsingDeadzone() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        source.setDevices(GamepadStateSource.DeviceState.connected(
                0,
                "pad",
                buttons(GLFW_GAMEPAD_BUTTON_DPAD_UP, GLFW_GAMEPAD_BUTTON_DPAD_RIGHT),
                -0.60f,
                0.60f));
        GamepadInputManager manager = new GamepadInputManager(source);

        PlayerInputState p1 = manager.poll(enabledBindings("auto", "none")).player1();

        int allDirections = AbstractPlayableSprite.INPUT_UP
                | AbstractPlayableSprite.INPUT_DOWN
                | AbstractPlayableSprite.INPUT_LEFT
                | AbstractPlayableSprite.INPUT_RIGHT;
        assertEquals(allDirections, p1.heldMask() & allDirections);
        assertEquals(allDirections, p1.pressedMask() & allDirections);
    }

    @Test
    void disabledControllersReturnNeutralAndResetPressedEdges() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_X)));
        GamepadInputManager manager = new GamepadInputManager(source);

        assertEquals(InputActionMasks.ACTION_A,
                manager.poll(enabledBindings("auto", "none")).player1().actionPressedMask());

        LogicalInputSnapshot disabled = manager.poll(disabledBindings());
        assertEquals(PlayerInputState.neutral(), disabled.player1());
        assertEquals(PlayerInputState.neutral(), disabled.player2());

        assertEquals(InputActionMasks.ACTION_A,
                manager.poll(enabledBindings("auto", "none")).player1().actionPressedMask());
    }

    @Test
    void virtualPadStaysOnPlayerOneRegardlessOfHardwareAssignments() {
        for (var bindings : List.of(disabledBindings(), enabledBindings("none", "auto"))) {
            var source = new FakeGamepadStateSource();
            if (!bindings.controllerEnabled()) source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_DPAD_UP)));
            var touch = new TouchControls(source);
            touch.context(TouchControlContext.GAMEPLAY);
            var layout = TouchControls.Layout.fit(480, 240, 40, 400, 224, HostWindow.Insets.NONE, 6.3, false);
            touch.touch(1, HostWindow.TouchAction.DOWN, layout, layout.jump().x(), layout.jump().y(), true);
            var manager = new GamepadInputManager(touch);
            manager.pollPhysicalDevices(bindings);
            var observed = manager.observedPlayers(bindings);
            var snapshot = manager.poll(bindings);
            assertEquals(AbstractPlayableSprite.INPUT_JUMP, snapshot.player1().heldMask());
            assertEquals(PlayerInputState.neutral(), snapshot.player2());
            assertEquals(snapshot.player1().heldMask(), observed.players().player1().heldMask());
            assertEquals(List.of(TouchControls.DEVICE_ID, -1), observed.owners());
        }
    }

    @Test
    void takingPlayerOneFromTheControllerLetsItPlayAlongsideTouch() {
        var source = new FakeGamepadStateSource();
        source.setDevices(connectedPad(7, buttons()));
        var touch = new TouchControls(source);
        touch.context(TouchControlContext.GAMEPLAY);
        var layout = TouchControls.Layout.fit(480, 240, 40, 400, 224, HostWindow.Insets.NONE, 6.3, false);
        var manager = new GamepadInputManager(touch);
        var shared = enabledBindings("none", "auto");
        touch.touch(1, HostWindow.TouchAction.DOWN, layout, layout.jump().x(), layout.jump().y(), true);
        manager.poll(shared);

        source.setDevices(connectedPad(7, buttons(GLFW_GAMEPAD_BUTTON_DPAD_UP)));
        manager.pollPhysicalDevices(shared);
        var observed = manager.observedPlayers(shared);
        var snapshot = manager.poll(shared);
        assertTrue(touch.visible());
        assertEquals(AbstractPlayableSprite.INPUT_JUMP, snapshot.player1().heldMask());
        assertEquals(AbstractPlayableSprite.INPUT_UP, snapshot.player2().heldMask());
        assertEquals(snapshot.player2().heldMask(), observed.players().player2().heldMask());
        assertEquals(List.of(TouchControls.DEVICE_ID, 7), observed.owners());

        // A screen without touch buttons doesn't hand player one to the controller.
        touch.enabled(false);
        var untouched = manager.poll(shared);
        assertEquals(PlayerInputState.neutral(), untouched.player1());
        assertEquals(AbstractPlayableSprite.INPUT_UP, untouched.player2().heldMask());
        touch.enabled(true);

        // Left on automatic, the controller still takes over as player one.
        source.setDevices(connectedPad(7, buttons(GLFW_GAMEPAD_BUTTON_DPAD_DOWN)));
        var automatic = manager.poll(enabledBindings("auto", "auto"));
        assertFalse(touch.visible());
        assertEquals(AbstractPlayableSprite.INPUT_DOWN, automatic.player1().heldMask());
        assertEquals(PlayerInputState.neutral(), automatic.player2());
    }

    @Test
    void secondConnectedPadMapsToPlayerTwoWhenBothPlayersAreAuto() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        source.setDevices(
                connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_X)),
                connectedPad(1, buttons(GLFW_GAMEPAD_BUTTON_B)));
        GamepadInputManager manager = new GamepadInputManager(source);

        LogicalInputSnapshot snapshot = manager.poll(enabledBindings("auto", "auto"));

        assertEquals(InputActionMasks.ACTION_A, snapshot.player1().actionHeldMask());
        assertEquals(InputActionMasks.ACTION_C, snapshot.player2().actionHeldMask());
    }

    @Test
    void playerOneNoneLeavesFirstPadAvailableForPlayerTwoAuto() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_A)));
        GamepadInputManager manager = new GamepadInputManager(source);

        LogicalInputSnapshot snapshot = manager.poll(enabledBindings("none", "auto"));

        assertEquals(PlayerInputState.neutral(), snapshot.player1());
        assertEquals(InputActionMasks.ACTION_B, snapshot.player2().actionHeldMask());
    }

    @Test
    void pressedEdgesFireOnceWhileHeldAndAgainAfterReleaseRepress() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);
        InputBindings bindings = enabledBindings("auto", "none");

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_X)));
        assertEquals(InputActionMasks.ACTION_A, manager.poll(bindings).player1().actionPressedMask());
        assertEquals(0, manager.poll(bindings).player1().actionPressedMask());

        source.setDevices(connectedPad(0, buttons()));
        assertEquals(0, manager.poll(bindings).player1().actionPressedMask());

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_X)));
        assertEquals(InputActionMasks.ACTION_A, manager.poll(bindings).player1().actionPressedMask());
    }

    @Test
    void mapsNorthFaceButtonToDebugModeTogglePressedEdge() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);
        InputBindings bindings = enabledBindings("auto", "none");

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_Y)));
        manager.poll(bindings);
        assertTrue(manager.isDebugModeTogglePressed());

        manager.poll(bindings);
        assertFalse(manager.isDebugModeTogglePressed());

        source.setDevices(connectedPad(0, buttons()));
        manager.poll(bindings);
        assertFalse(manager.isDebugModeTogglePressed());

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_Y)));
        manager.poll(bindings);
        assertTrue(manager.isDebugModeTogglePressed());
    }

    @Test
    void mapsLeftBumperToRewindHeldWhileButtonIsDown() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);
        InputBindings bindings = enabledBindings("auto", "none");

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_LEFT_BUMPER)));
        manager.poll(bindings);
        assertTrue(manager.isRewindHeld());
        manager.poll(bindings);
        assertTrue(manager.isRewindHeld());

        source.setDevices(connectedPad(0, buttons()));
        manager.poll(bindings);
        assertFalse(manager.isRewindHeld());
    }

    @Test
    void disabledControllerClearsDebugModeAndRewindGamepadState() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_Y, GLFW_GAMEPAD_BUTTON_LEFT_BUMPER)));
        manager.poll(enabledBindings("auto", "none"));
        assertTrue(manager.isDebugModeTogglePressed());
        assertTrue(manager.isRewindHeld());

        manager.poll(disabledBindings());
        assertFalse(manager.isDebugModeTogglePressed());
        assertFalse(manager.isRewindHeld());
    }

    @Test
    void mapsBackButtonToBackButtonPressedEdge() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);
        InputBindings bindings = enabledBindings("auto", "none");

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_BACK)));
        manager.poll(bindings);
        assertTrue(manager.isBackButtonPressed());

        manager.poll(bindings);
        assertFalse(manager.isBackButtonPressed());

        source.setDevices(connectedPad(0, buttons()));
        manager.poll(bindings);
        assertFalse(manager.isBackButtonPressed());

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_BACK)));
        manager.poll(bindings);
        assertTrue(manager.isBackButtonPressed());
    }

    @Test
    void mapsRightBumperToFrameStepTogglePressedEdge() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);
        InputBindings bindings = enabledBindings("auto", "none");

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)));
        manager.poll(bindings);
        assertTrue(manager.isFrameStepTogglePressed());

        manager.poll(bindings);
        assertFalse(manager.isFrameStepTogglePressed());

        source.setDevices(connectedPad(0, buttons()));
        manager.poll(bindings);
        assertFalse(manager.isFrameStepTogglePressed());

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)));
        manager.poll(bindings);
        assertTrue(manager.isFrameStepTogglePressed());
    }

    @Test
    void disabledControllerClearsBackButtonAndFrameStepGamepadState() {
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        GamepadInputManager manager = new GamepadInputManager(source);

        source.setDevices(connectedPad(0, buttons(GLFW_GAMEPAD_BUTTON_BACK, GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER)));
        manager.poll(enabledBindings("auto", "none"));
        assertTrue(manager.isBackButtonPressed());
        assertTrue(manager.isFrameStepTogglePressed());

        manager.poll(disabledBindings());
        assertFalse(manager.isBackButtonPressed());
        assertFalse(manager.isFrameStepTogglePressed());
    }

    private static GamepadStateSource.DeviceState connectedPad(int joystickId, boolean[] buttons) {
        return GamepadStateSource.DeviceState.connected(joystickId, "pad-" + joystickId, buttons, 0.0f, 0.0f);
    }

    private static boolean[] buttons(int... pressedButtons) {
        boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
        for (int button : pressedButtons) {
            buttons[button] = true;
        }
        return buttons;
    }

    private static InputBindings enabledBindings(String player1, String player2) {
        return new InputBindings(
                0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0,
                true,
                0.35,
                player1,
                player2,
                -1,
                -1,
                -1);
    }

    private static InputBindings disabledBindings() {
        return new InputBindings(
                0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0, 0, 0,
                false,
                0.35,
                "auto",
                "auto",
                -1,
                -1,
                -1);
    }

    private static final class FakeGamepadStateSource implements GamepadStateSource {
        private final List<DeviceState> devices = new ArrayList<>();

        void setDevices(DeviceState... devices) {
            this.devices.clear();
            this.devices.addAll(List.of(devices));
        }

        @Override
        public List<DeviceState> pollDevices() {
            return List.copyOf(devices);
        }
    }
}
