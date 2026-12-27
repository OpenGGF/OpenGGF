package com.openggf.desktop;

import com.openggf.desktop.DisplayWindowController;
import com.openggf.desktop.DisplayWindowController.*;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

final class GlfwDisplay implements Desktop {
    private final long window;
    private Placement normal;
    GlfwDisplay(long window) {
        this.window = window;
        normal = readPlacement(false);
    }

    @Override public void observeWindowed() {
        if (glfwGetWindowAttrib(window, GLFW_MAXIMIZED) != GLFW_TRUE
                && glfwGetWindowAttrib(window, GLFW_ICONIFIED) != GLFW_TRUE) {
            normal = readPlacement(false);
        }
    }

    @Override public Placement placement() {
        boolean maximized = glfwGetWindowAttrib(window, GLFW_MAXIMIZED) == GLFW_TRUE;
        // Restore requests are asynchronous; retain bounds observed before maximisation.
        if (maximized) glfwRestoreWindow(window);
        return new Placement(normal.x(), normal.y(), normal.width(), normal.height(), maximized);
    }

    private Placement readPlacement(boolean maximized) {
        int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
        if (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) glfwGetWindowPos(window, x, y);
        glfwGetWindowSize(window, w, h);
        return new Placement(x[0], y[0], w[0], h[0], maximized);
    }

    @Override public Monitor monitor() {
        long attached = glfwGetWindowMonitor(window);
        if (attached != NULL) return describe(attached);
        long selected = glfwGetPrimaryMonitor();
        // Wayland intentionally does not expose global window positions.
        if (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) {
            int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
            glfwGetWindowPos(window, x, y);
            glfwGetWindowSize(window, w, h);
            var monitors = glfwGetMonitors();
            long best = 0;
            if (monitors != null) for (int i = 0; i < monitors.limit(); i++) {
                Monitor candidate = describe(monitors.get(i));
                if (candidate == null) continue;
                long area = DisplayWindowController.overlap(x[0], y[0], w[0], h[0], candidate);
                if (area > best) { best = area; selected = candidate.handle(); }
            }
        }
        return describe(selected);
    }

    @Override public OutputObservation outputObservation() {
        // Only an unattached Wayland window needs the connected list; this runs every frame.
        boolean wayland = glfwGetPlatform() == GLFW_PLATFORM_WAYLAND;
        Monitor attached = describe(glfwGetWindowMonitor(window));
        if (attached != null || !wayland) {
            return DisplayWindowController.observeOutput(wayland, attached,
                    attached != null ? attached : monitor(), List.of());
        }
        var connected = new ArrayList<Monitor>();
        var handles = glfwGetMonitors();
        if (handles != null) for (int i = 0; i < handles.limit(); i++) {
            var monitor = describe(handles.get(i));
            if (monitor != null) connected.add(monitor);
        }
        return DisplayWindowController.observeOutput(true, null, monitor(), connected);
    }

    private Monitor describe(long monitor) {
        var video = monitor == NULL ? null : glfwGetVideoMode(monitor);
        if (video == null) return null;
        int[] x = new int[1], y = new int[1];
        glfwGetMonitorPos(monitor, x, y);
        return new Monitor(monitor, x[0], y[0], video.width(), video.height(), video.refreshRate());
    }

    @Override public void windowed(Placement p) {
        glfwSetWindowAttrib(window, GLFW_DECORATED, GLFW_TRUE);
        glfwSetWindowMonitor(window, NULL, p.x(), p.y(), p.width(), p.height(), GLFW_DONT_CARE);
        if (p.maximized()) glfwMaximizeWindow(window);
    }

    @Override public void fullscreen(Mode mode, Monitor monitor) {
        boolean borderless = mode == Mode.BORDERLESS;
        glfwSetWindowAttrib(window, GLFW_AUTO_ICONIFY, borderless ? GLFW_FALSE : GLFW_TRUE);
        glfwSetWindowAttrib(window, GLFW_DECORATED, borderless ? GLFW_FALSE : GLFW_TRUE);
        // Wayland requires compositor fullscreen: ordinary windows cannot position themselves.
        int platform = glfwGetPlatform();
        boolean wayland = platform == GLFW_PLATFORM_WAYLAND;
        boolean attach = !borderless || wayland;
        // GLFW ignores show requests after attaching a monitor. Wayland needs
        // a shell surface first, and Cocoa's monitor switch never orders a hidden window front.
        if (attach && (wayland || platform == GLFW_PLATFORM_COCOA)
                && glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE) {
            glfwShowWindow(window);
        }
        glfwSetWindowMonitor(window, attach ? monitor.handle() : NULL,
                monitor.x(), monitor.y(), monitor.width(), monitor.height(), monitor.refreshRate());
    }
}
