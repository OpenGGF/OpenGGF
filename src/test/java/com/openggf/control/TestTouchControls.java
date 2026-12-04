package com.openggf.control;

import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.platform.HostWindow;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static com.openggf.platform.HostWindow.TouchAction.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;

class TestTouchControls {
    @Test
    void quickTapSurvivesRepeatedPhysicalPollsAndSlidesAcrossButtons() {
        var controls = new TouchControls(GamepadStateSource.noop());
        var layout = geometry(400, 0);
        controls.enabled(true);

        controls.touch(1, DOWN, layout, 30, 180);
        controls.touch(2, DOWN, layout, 380, 188);
        controls.touch(2, UP, layout, 380, 188);
        for (int i = 0; i < 3; i++) {
            var pad = controls.pollDevices().getFirst();
            assertTrue(pad.buttonDown(GLFW_GAMEPAD_BUTTON_X));
            assertTrue(pad.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT));
            assertTrue(pad.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_UP));
        }

        controls.acknowledge();
        assertFalse(controls.pollDevices().getFirst().buttonDown(GLFW_GAMEPAD_BUTTON_X));
        controls.touch(1, MOVE, layout, 382, 145);
        var slid = controls.pollDevices().getFirst();
        assertTrue(slid.buttonDown(GLFW_GAMEPAD_BUTTON_START));
        assertFalse(slid.buttonDown(GLFW_GAMEPAD_BUTTON_DPAD_RIGHT));
    }

    @Test
    void controllerActivityHidesTouchAndNextTouchRestoresIt() {
        boolean[] buttons = new boolean[15];
        var controller = new AtomicReference<>(GamepadStateSource.DeviceState.connected(5, "Pad", buttons, 0, 0));
        var controls = new TouchControls(() -> List.of(controller.get()));
        controls.enabled(true);
        assertTrue(controls.visible());
        assertNotEquals(5, controls.pollDevices().getFirst().joystickId());

        buttons[0] = true;
        controller.set(GamepadStateSource.DeviceState.connected(5, "Pad", buttons, 0, 0));
        assertEquals(5, controls.pollDevices().getFirst().joystickId());
        assertFalse(controls.visible());

        controls.touch(1, DOWN, geometry(400, 0), 380, 180);
        assertTrue(controls.pollDevices().getFirst().buttonDown(GLFW_GAMEPAD_BUTTON_X));
        assertTrue(controls.visible());
    }

    @Test
    void menuTapLatchesThroughReleaseAndDragScrollsWithoutClick() {
        var pointer = new TouchMenuPointer();
        var input = new InputHandler();
        pointer.touch(input, 1, DOWN, 10, 10, 1);
        pointer.touch(input, 1, UP, 10, 10, 1);
        assertTrue(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        input.update();
        assertFalse(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        pointer.touch(input, 1, DOWN, 40, 60, 1);
        pointer.touch(input, 1, MOVE, 40, 15, 1);
        pointer.touch(input, 1, UP, 40, 15, 1);
        assertFalse(input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT));
        assertTrue(MouseWheel.of(input).notches() < 0);
    }

    @Test
    void overlayKeepsTheCentreClearAndCanUsePillarboxPixels() {
        var layout = TouchControls.Layout.fit(480, 240, 40, 8, 400, 224, 320, HostWindow.Insets.NONE);
        assertTrue(layout.pad().x() + layout.pad().width() <= 80);
        assertTrue(layout.jump().x() >= 400);
        try (var context = PresentationOffscreenTestContext.openConfigured(480, 240,
                PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            var renderer = PixelFontTextRenderer.menu();
            try {
                glViewport(0, 0, 480, 240);
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                new TouchControls(GamepadStateSource.noop()).draw(layout, renderer);
                assertTrue(blueAt(8, 180) > 0);
                assertEquals(0, blueAt(200, 180));
            } finally {
                renderer.cleanup();
            }
        }
    }

    private static TouchControls.Layout geometry(int width, int viewportX) {
        return TouchControls.Layout.fit(width, 224, viewportX, 0, 400, 224, 320, HostWindow.Insets.NONE);
    }

    private static int blueAt(int x, int topY) {
        ByteBuffer pixel = ByteBuffer.allocateDirect(4);
        glReadPixels(x, 239 - topY, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        return Byte.toUnsignedInt(pixel.get(2));
    }
}
