package com.openggf.desktop;

import com.openggf.platform.HostWindow.TextInput;
import com.openggf.platform.HostWindow;
import com.openggf.platform.gl.GlAside;
import org.lwjgl.glfw.GLFWDropCallback;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.system.NativeResource;
import org.lwjgl.system.Platform;

import java.util.ArrayList;
import java.util.function.Supplier;

import static org.lwjgl.glfw.Callbacks.glfwFreeCallbacks;
import static org.lwjgl.glfw.GLFW.*;

final class GlfwHostWindow implements HostWindow {
    private long handle;
    private NativeResource binding;
    private boolean initialized;
    private DisplayWindowController display;
    private GlfwDisplay monitor;
    private final Events events;
    private final boolean mouseTouch;

    GlfwHostWindow(String title, int width, int height, Events events, boolean mouseTouch) {
        this.events = events;
        this.mouseTouch = mouseTouch;
        try {
            open(title, width, height);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private void open(String title, int width, int height) {
        GLFWErrorCallback.createPrint(System.err).set();
        GlfwTextInputAdapter.configureBeforeInit();
        if (!glfwInit()) {
            if (Platform.get() == Platform.LINUX && glfwGetError(null) == GLFW_PLATFORM_UNAVAILABLE) {
                throw new IllegalStateException(com.openggf.i18n.UiMessages.text("desktop.display.unavailable"));
            }
            throw new IllegalStateException("Unable to initialize GLFW");
        }
        initialized = true;
        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);
        glfwWindowHint(GLFW_SCALE_TO_MONITOR, GLFW_TRUE);
        WindowIconLoader.applyWindowClassHints();
        handle = DesktopGlProfile.createGameWindow(width, height, title);
        if (handle == 0) {
            DesktopGlProfile minimum = DesktopGlProfile.MINIMUM;
            throw new IllegalStateException("Failed to create the game window. OpenGGF requires OpenGL "
                    + minimum.major() + "." + minimum.minor() + " core or later"
                    + (Platform.get() == Platform.LINUX ? " or OpenGL ES 3.0 via EGL." : "."));
        }
        WindowIconLoader.apply(handle);
        glfwSetDropCallback(handle, (window, count, names) -> {
            var paths = new ArrayList<String>(Math.min(count, 16));
            for (int i = 0; i < Math.min(count, 16); i++) paths.add(GLFWDropCallback.getName(names, i));
            events.filesDropped(paths);
        });
        var mouse = new MousePointer(events);
        glfwSetCursorPosCallback(handle, (window, x, y) -> mouse.move(x, y));
        glfwSetMouseButtonCallback(handle, (window, button, action, mods) -> {
            if (mouseTouch && button == GLFW_MOUSE_BUTTON_LEFT) {
                double[] x = new double[1], y = new double[1];
                glfwGetCursorPos(handle, x, y);
                mouse.contact(action == GLFW_PRESS, x[0], y[0]);
            } else events.pointerButton(button, action);
        });
        glfwSetScrollCallback(handle, (window, x, y) -> events.scroll(x, y));
        glfwSetFramebufferSizeCallback(handle, (window, w, h) -> events.resized(w, h));
        glfwSetWindowCloseCallback(handle, window -> {
            glfwSetWindowShouldClose(window, false);
            events.exitRequested();
        });
        glfwSetWindowFocusCallback(handle, (window, focused) -> mouse.focusChanged(focused));
        glfwSetWindowIconifyCallback(handle, (window, iconified) -> events.iconified(iconified));
        if (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND) {
            long primary = glfwGetPrimaryMonitor();
            var mode = primary == 0 ? null : glfwGetVideoMode(primary);
            var size = size();
            if (mode != null) glfwSetWindowPos(handle, (mode.width() - size.width()) / 2,
                    (mode.height() - size.height()) / 2);
        }
        glfwMakeContextCurrent(handle);
        monitor = new GlfwDisplay(handle);
        display = new DisplayWindowController(monitor);
    }

    @Override public void show() {
        glfwShowWindow(handle);
        if (binding == null) {
            boolean embedded = glfwGetWindowAttrib(handle, GLFW_CLIENT_API) == GLFW_OPENGL_ES_API;
            binding = DesktopGlProfile.bindCurrent(embedded);
            if (embedded && !LwjglGlesDriver.hasWindowStencil()) {
                close();
                throw new IllegalStateException(com.openggf.i18n.UiMessages.text("desktop.display.stencil"));
            }
        }
    }

    @Override public boolean visibleOnDisplay() {
        return handle != 0 && glfwGetPlatform() != GLFW_PLATFORM_NULL
                && glfwGetWindowAttrib(handle, GLFW_VISIBLE) == GLFW_TRUE
                && glfwGetPrimaryMonitor() != 0
                && (glfwGetPlatform() != GLFW_PLATFORM_X11 || !X11Display.isVirtual(System::getenv));
    }

    @Override public Size size() {
        int[] width = new int[1], height = new int[1];
        glfwGetWindowSize(handle, width, height);
        return new Size(width[0], height[0]);
    }

    @Override public Size framebufferSize() {
        int[] width = new int[1], height = new int[1];
        glfwGetFramebufferSize(handle, width, height);
        return new Size(width[0], height[0]);
    }

    @Override public Output output() {
        return display.output();
    }
    @Override public void pollEvents() { glfwPollEvents(); }
    @Override public void swapBuffers() { glfwSwapBuffers(handle); }
    @Override public void swapInterval(int interval) { glfwSwapInterval(interval); }
    @Override public boolean shouldClose() { return glfwWindowShouldClose(handle); }
    @Override public void requestExit() { glfwSetWindowShouldClose(handle, true); }
    @Override public boolean focused() { return glfwGetWindowAttrib(handle, GLFW_FOCUSED) == GLFW_TRUE; }
    @Override public boolean iconified() { return glfwGetWindowAttrib(handle, GLFW_ICONIFIED) == GLFW_TRUE; }
    @Override public boolean namesKeys() { return true; }
    @Override public String keyName(int key) {
        // Unmapped positions such as WORLD_2 on X11 would report GLFW_INVALID_VALUE on every layout refresh.
        return glfwGetKeyScancode(key) < 0 ? null : glfwGetKeyName(key, 0);
    }
    @Override public String readClipboard() { return glfwGetClipboardString(handle); }
    @Override public boolean writeClipboard(String text) { return writeClipboard(handle, text); }

    static boolean writeClipboard(long window, String text) {
        glfwGetError(null);
        glfwSetClipboardString(window, text);
        return glfwGetError(null) == GLFW_NO_ERROR;
    }
    @Override public TextInput textInput(Supplier<TextViewport> viewport) {
        return GlfwTextInputAdapter.attach(handle, events, viewport);
    }
    @Override public boolean supportsWindowManagement() { return true; }
    @Override public boolean applyDisplayMode(String mode) { return display.apply(mode); }
    @Override public boolean windowed() { return display.isWindowed(); }

    @Override public Size availableSize() {
        var current = monitor.monitor();
        if (current == null) return new Size(0, 0);
        int[] width = new int[1], height = new int[1];
        glfwGetMonitorWorkarea(current.handle(), new int[1], new int[1], width, height);
        return new Size(width[0], height[0]);
    }
    @Override public Size availableClientSize() {
        var available = availableSize();
        if (available.width() <= 0 || available.height() <= 0) return available;
        int[] left = new int[1], top = new int[1], right = new int[1], bottom = new int[1];
        glfwGetWindowFrameSize(handle, left, top, right, bottom);
        return new Size(Math.max(1, available.width() - left[0] - right[0]),
                Math.max(1, available.height() - top[0] - bottom[0]));
    }
    @Override public boolean maximized() {
        return glfwGetWindowAttrib(handle, GLFW_MAXIMIZED) == GLFW_TRUE || glfwGetWindowMonitor(handle) != 0;
    }
    @Override public void resize(int width, int height) { glfwSetWindowSize(handle, width, height); }
    @Override public void sizeLimits(int width, int height) {
        glfwSetWindowSizeLimits(handle, width, height, GLFW_DONT_CARE, GLFW_DONT_CARE);
    }
    @Override public void aspectRatio(int numerator, int denominator) {
        glfwSetWindowAspectRatio(handle, numerator, denominator);
    }

    @Override public void close() {
        GlAside.closeAll();
        if (binding != null) {
            binding.free();
            binding = null;
        }
        if (handle != 0) {
            // The experimental preedit callback is outside GLFW's standard callback list.
            if (org.lwjgl.glfw.GLFW.Functions.SetPreeditCallback != 0) {
                var preedit = glfwSetPreeditCallback(handle, null);
                if (preedit != null) preedit.free();
            }
            glfwFreeCallbacks(handle);
            glfwDestroyWindow(handle);
            handle = 0;
        }
        if (initialized) {
            glfwTerminate();
            initialized = false;
        }
        var error = glfwSetErrorCallback(null);
        if (error != null) error.free();
    }

    static final class MousePointer {
        private static final int TOUCH_MOUSE_ID = 0;
        private final Events events;
        private boolean mouseContact;

        MousePointer(Events events) {
            this.events = events;
        }

        void move(double x, double y) {
            if (mouseContact) events.touch(TOUCH_MOUSE_ID, TouchAction.MOVE, x, y);
            else events.pointerMoved(x, y);
        }

        void contact(boolean pressed, double x, double y) {
            // GLFW can report a synthetic release after the focus callback cancels the contact.
            if (pressed || mouseContact) {
                mouseContact = pressed;
                events.touch(TOUCH_MOUSE_ID, pressed ? TouchAction.DOWN : TouchAction.UP, x, y);
            }
        }

        void focusChanged(boolean focused) {
            if (!focused && mouseContact) {
                events.touch(TOUCH_MOUSE_ID, TouchAction.CANCEL, 0, 0);
                mouseContact = false;
            }
            events.focused(focused);
        }
    }
}
