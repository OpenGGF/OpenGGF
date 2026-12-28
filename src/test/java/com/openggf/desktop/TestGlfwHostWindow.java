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
    private static final DisplayWindowController.Monitor MONITOR =
            new DisplayWindowController.Monitor(2, 0, 0, 1366, 768, 60);

    @Test
    void timedWaitKeepsSubMillisecondRemaindersBlockingOnWindows() {
        var window = mock(GlfwHostWindow.class, CALLS_REAL_METHODS);
        try (var glfw = mockStatic(GLFW.class)) {
            glfw.when(GLFW::glfwGetPlatform).thenReturn(GLFW.GLFW_PLATFORM_WIN32);
            window.waitEvents(125_000);
            window.waitEvents(32_900_000);
            glfw.verify(() -> GLFW.glfwWaitEventsTimeout(0.001));
            glfw.verify(() -> GLFW.glfwWaitEventsTimeout(0.033));

            glfw.when(GLFW::glfwGetPlatform).thenReturn(GLFW.GLFW_PLATFORM_X11);
            window.waitEvents(125_000);
            glfw.verify(() -> GLFW.glfwWaitEventsTimeout(0.000125));
        }
    }

    @Test
    void hiddenStartupWindowIsShownBeforeAttachingTheMonitorOnWaylandAndCocoa() {
        checkEarlyShow(GLFW.GLFW_PLATFORM_WAYLAND, DisplayWindowController.Mode.BORDERLESS);
        checkEarlyShow(GLFW.GLFW_PLATFORM_WAYLAND, DisplayWindowController.Mode.FULLSCREEN);
        checkEarlyShow(GLFW.GLFW_PLATFORM_COCOA, DisplayWindowController.Mode.FULLSCREEN);
    }

    private static void checkEarlyShow(int platform, DisplayWindowController.Mode mode) {
        try (var glfw = mockStatic(GLFW.class)) {
            glfw.when(GLFW::glfwGetPlatform).thenReturn(platform);
            new GlfwDisplay(1).fullscreen(mode, MONITOR);

            var order = inOrder(GLFW.class);
            order.verify(glfw, () -> GLFW.glfwShowWindow(1));
            order.verify(glfw, () -> GLFW.glfwSetWindowMonitor(1, 2, 0, 0, 1366, 768, 60));
        }
    }

    @Test
    void x11AndWindowsUseTheNormalShowAfterAttachingTheMonitor() {
        for (int platform : new int[] { GLFW.GLFW_PLATFORM_X11, GLFW.GLFW_PLATFORM_WIN32 }) {
            try (var glfw = mockStatic(GLFW.class)) {
                glfw.when(GLFW::glfwGetPlatform).thenReturn(platform);
                new GlfwDisplay(1).fullscreen(DisplayWindowController.Mode.FULLSCREEN, MONITOR);

                glfw.verify(() -> GLFW.glfwSetWindowMonitor(1, 2, 0, 0, 1366, 768, 60));
                glfw.verify(() -> GLFW.glfwShowWindow(1), never());
            }
        }
    }

    @Test
    void cocoaSkipsTheEarlyShowForBorderlessAndVisibleWindows() {
        try (var glfw = mockStatic(GLFW.class)) {
            glfw.when(GLFW::glfwGetPlatform).thenReturn(GLFW.GLFW_PLATFORM_COCOA);
            var display = new GlfwDisplay(1);
            display.fullscreen(DisplayWindowController.Mode.BORDERLESS, MONITOR);
            glfw.verify(() -> GLFW.glfwSetWindowMonitor(1, 0, 0, 0, 1366, 768, 60));

            glfw.when(() -> GLFW.glfwGetWindowAttrib(1, GLFW.GLFW_VISIBLE)).thenReturn(GLFW.GLFW_TRUE);
            display.fullscreen(DisplayWindowController.Mode.FULLSCREEN, MONITOR);
            glfw.verify(() -> GLFW.glfwSetWindowMonitor(1, 2, 0, 0, 1366, 768, 60));
            glfw.verify(() -> GLFW.glfwShowWindow(1), never());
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
