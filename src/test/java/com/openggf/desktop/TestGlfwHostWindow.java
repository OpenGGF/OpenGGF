package com.openggf.desktop;

import com.openggf.platform.HostWindow;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static com.openggf.platform.HostWindow.TouchAction.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

class TestGlfwHostWindow {
    @Test
    void waylandMapsTheHiddenStartupWindowBeforeAttachingEitherFullscreenMode() {
        var monitor = new DisplayWindowController.Monitor(2, 0, 0, 1366, 768, 60);
        for (var mode : new DisplayWindowController.Mode[] {
                DisplayWindowController.Mode.BORDERLESS, DisplayWindowController.Mode.FULLSCREEN }) {
            try (var glfw = mockStatic(GLFW.class)) {
                glfw.when(GLFW::glfwGetPlatform).thenReturn(GLFW.GLFW_PLATFORM_WAYLAND);
                new GlfwDisplay(1).fullscreen(mode, monitor);

                var order = inOrder(GLFW.class);
                order.verify(glfw, () -> GLFW.glfwShowWindow(1));
                order.verify(glfw, () -> GLFW.glfwSetWindowMonitor(1, 2, 0, 0, 1366, 768, 60));
            }
        }
    }

    @Test
    void keyNamesSkipUnmappedPositionsAndRespectTheCurrentLayout() {
        var window = mock(GlfwHostWindow.class, CALLS_REAL_METHODS);
        try (var glfw = mockStatic(GLFW.class)) {
            glfw.when(() -> GLFW.glfwGetKeyScancode(GLFW.GLFW_KEY_WORLD_2)).thenReturn(-1);
            glfw.when(() -> GLFW.glfwGetKeyScancode(GLFW.GLFW_KEY_A)).thenReturn(38);
            glfw.when(() -> GLFW.glfwGetKeyName(GLFW.GLFW_KEY_A, 0)).thenReturn("q");

            assertNull(window.keyName(GLFW.GLFW_KEY_WORLD_2));
            glfw.verify(() -> GLFW.glfwGetKeyName(GLFW.GLFW_KEY_WORLD_2, 0), never());
            assertEquals("q", window.keyName(GLFW.GLFW_KEY_A));
        }
    }

    @Test
    void focusLossCancelsTheContactBeforeTheWindowReportsBlur() {
        var events = mock(HostWindow.Events.class);
        var mouse = new GlfwHostWindow.MousePointer(events);
        mouse.contact(true, 10, 20);
        mouse.move(11, 21);
        mouse.focusChanged(false);
        mouse.contact(false, 11, 21);
        mouse.focusChanged(true);
        mouse.move(12, 22);
        mouse.contact(true, 12, 22);
        mouse.contact(false, 12, 22);

        var order = inOrder(events);
        order.verify(events).touch(0, DOWN, 10, 20);
        order.verify(events).touch(0, MOVE, 11, 21);
        order.verify(events).touch(0, CANCEL, 0, 0);
        order.verify(events).focused(false);
        order.verify(events).focused(true);
        order.verify(events).pointerMoved(12, 22);
        order.verify(events).touch(0, DOWN, 12, 22);
        order.verify(events).touch(0, UP, 12, 22);
        org.mockito.Mockito.verifyNoMoreInteractions(events);
    }
}
