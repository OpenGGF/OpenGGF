package com.openggf.desktop;

import com.openggf.platform.gl.GlAside;
import com.openggf.platform.gl.GlDriver;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

/** A second context for another thread, next to the one that is current on this thread. */
abstract class DesktopAside implements GlAside.Context {
    private static final int[] SAME = {GLFW_CLIENT_API, GLFW_CONTEXT_CREATION_API, GLFW_CONTEXT_VERSION_MAJOR, GLFW_CONTEXT_VERSION_MINOR,
            GLFW_OPENGL_PROFILE, GLFW_OPENGL_FORWARD_COMPAT};
    private GlDriver driver;
    private Runnable bind, unbind;

    /**
     * Null if the current context is neither a window's nor a surfaceless one.
     *
     * @param bind tells LWJGL what the context can do, on the thread that is about to draw with it
     */
    static GlAside.Context open(GlDriver driver, Runnable bind, Runnable unbind) {
        DesktopEglContext surfaceless = DesktopEglContext.current();
        // A software renderer's process has no business with GLFW.
        DesktopAside aside = surfaceless != null ? surfaceless.aside() : DesktopGlProfile.hasWindow() ? hiddenWindow() : null;
        if (aside == null) return null;
        aside.driver = driver;
        aside.bind = bind;
        aside.unbind = unbind;
        return aside;
    }

    abstract void makeCurrent(boolean here);

    @Override public final GlDriver enter() {
        makeCurrent(true);
        bind.run();
        return driver;
    }

    @Override public final void leave() {
        unbind.run();
        makeCurrent(false);
    }

    /** GLFW makes no context without a window. This one is never shown. */
    private static DesktopAside hiddenWindow() {
        long window = glfwGetCurrentContext();
        if (window == NULL) return null;
        glfwDefaultWindowHints();
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        for (int hint : SAME) glfwWindowHint(hint, glfwGetWindowAttrib(window, hint));
        long hidden = glfwCreateWindow(1, 1, "", NULL, window);
        return hidden == NULL ? null : new DesktopAside() {
            @Override void makeCurrent(boolean here) { glfwMakeContextCurrent(here ? hidden : NULL); }
            @Override public void close() { glfwDestroyWindow(hidden); }
        };
    }
}
