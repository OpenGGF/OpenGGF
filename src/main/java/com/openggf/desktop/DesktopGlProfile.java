package com.openggf.desktop;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.NativeResource;
import org.lwjgl.system.Platform;

import java.util.List;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

/** Game window contexts in preference order. The GL driver reports the granted version to the shader loader. */
public enum DesktopGlProfile {
    GL_41(4, 1),
    GL_40(4, 0),
    GL_33(3, 3),
    ES_30(3, 0);

    // GLFW maps a 3.x request to Apple's 3.2 core profile. Keep the original 4.1
    // window and shader versions together on macOS, including hidden capture windows.
    public static final List<DesktopGlProfile> REQUEST_ORDER = requestOrder(Platform.get());
    public static final DesktopGlProfile MINIMUM = REQUEST_ORDER.getLast();

    static List<DesktopGlProfile> requestOrder(Platform platform) {
        return platform == Platform.MACOSX ? List.of(GL_41) : List.of(GL_41, GL_40, GL_33);
    }

    // Hidden core windows and EGL capture tools have their own explicit API contract.
    static List<DesktopGlProfile> gameProfiles(Platform platform, boolean forceEs) {
        if (platform != Platform.LINUX) return requestOrder(platform);
        return forceEs ? List.of(ES_30) : List.of(GL_41, GL_40, GL_33, ES_30);
    }

    static long createGameWindow(int width, int height, String title) {
        return createWindow(width, height, title,
                gameProfiles(Platform.get(), "es".equals(System.getProperty("openggf.desktop.gl"))));
    }

    private static volatile boolean hasWindow;
    private final int major;
    private final int minor;

    DesktopGlProfile(int major, int minor) {
        this.major = major;
        this.minor = minor;
    }

    public int major() { return major; }
    public int minor() { return minor; }
    public int glslVersion() { return major * 100 + minor * 10; }

    /** Bind the selected API after the host makes the context current, until the host closes it. */
    public static NativeResource bindCurrent(boolean embedded) {
        if (embedded) return LwjglGlesDriver.bindCurrent();
        GL.createCapabilities();
        return () -> GL.setCapabilities(null);
    }

    /** Creates a current, windowless context using the same core profile order as the desktop window. */
    public static NativeResource createSurfacelessContext(int width, int height, boolean coreProfile, boolean embedded) {
        return DesktopEglContext.create(width, height, coreProfile, embedded);
    }

    /**
     * Keep the existing 4.1 request on capable drivers, including macOS. Retry only
     * unavailable contexts, retaining the caller's visibility, DPI and other window hints.
     */
    public static long createCoreWindow(int width, int height, String title) {
        return createWindow(width, height, title, REQUEST_ORDER);
    }

    private static long createWindow(int width, int height, String title, List<DesktopGlProfile> profiles) {
        if (profiles.size() == 1) return profiles.getFirst().createWindow(width, height, title);

        try (var probe = new ContextProbe()) {
            probe.tryEs = profiles.getLast() == ES_30;
            probe.previous = glfwSetErrorCallback(probe);
            try {
                for (DesktopGlProfile profile : profiles) {
                    probe.canRetry = profile != profiles.getLast();
                    long window = profile.createWindow(width, height, title);
                    if (window != NULL || !probe.canRetry || !probe.unavailable(glfwGetError(null))) {
                        return window;
                    }
                }
                return NULL;
            } finally {
                glfwSetErrorCallback(probe.previous);
            }
        }
    }

    /** Whether this process draws in windows. */
    static boolean hasWindow() { return hasWindow; }

    private long createWindow(int width, int height, String title) {
        hasWindow = true;
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, major);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, minor);
        if (this == ES_30) {
            // GLX need not expose ES. Drop both core-only hints left by the previous attempt.
            glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API);
            glfwWindowHint(GLFW_CONTEXT_CREATION_API, GLFW_EGL_CONTEXT_API);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_ANY_PROFILE);
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_FALSE);
        } else {
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        }
        return glfwCreateWindow(width, height, title, NULL, NULL);
    }

    /** GLFW reports a rejected version before createWindow returns. Forward real errors and the last failure. */
    private static final class ContextProbe extends GLFWErrorCallback {
        private final Thread owner = Thread.currentThread();
        private GLFWErrorCallback previous;
        private boolean canRetry;
        private boolean tryEs;

        private boolean unavailable(int error) {
            return error == GLFW_VERSION_UNAVAILABLE || error == GLFW_FORMAT_UNAVAILABLE
                    || (tryEs && error == GLFW_API_UNAVAILABLE);
        }

        @Override
        public void invoke(int error, long description) {
            if (Thread.currentThread() == owner && canRetry && unavailable(error)) return;
            if (previous != null) previous.invoke(error, description);
        }
    }

    /** GLFW may grant a newer context than requested. Never retain a previous context's capabilities. */
    public static DesktopGlProfile current() {
        if (MINIMUM == GL_41) return GL_41;
        var capabilities = GL.getCapabilities();
        if (capabilities.OpenGL41) return GL_41;
        if (capabilities.OpenGL40) return GL_40;
        if (capabilities.OpenGL33) return GL_33;
        throw new IllegalStateException("OpenGGF requires OpenGL 3.3 or later");
    }
}
