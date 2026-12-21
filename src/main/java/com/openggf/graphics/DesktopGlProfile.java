package com.openggf.graphics;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.system.MemoryUtil.NULL;

/** Desktop core contexts in preference order. Only window creation and shader compilation need this policy. */
public enum DesktopGlProfile {
    GL_41(4, 1),
    GL_40(4, 0),
    GL_33(3, 3);

    private final int major;
    private final int minor;
    private final String directive;

    DesktopGlProfile(int major, int minor) {
        this.major = major;
        this.minor = minor;
        this.directive = "#version " + glslVersion() + " core";
    }

    public int major() { return major; }
    public int minor() { return minor; }
    public int glslVersion() { return major * 100 + minor * 10; }
    public String directive() { return directive; }

    /**
     * Keep the existing 4.1 request on capable drivers, including macOS. Retry only
     * unavailable contexts, retaining the caller's visibility, DPI and other window hints.
     */
    public static long createCoreWindow(int width, int height, String title) {
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
        try (var probe = new ContextProbe()) {
            probe.previous = glfwSetErrorCallback(probe);
            try {
                for (DesktopGlProfile profile : values()) {
                    probe.canRetry = profile != GL_33;
                    glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, profile.major);
                    glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, profile.minor);
                    long window = glfwCreateWindow(width, height, title, NULL, NULL);
                    if (window != NULL || !probe.canRetry || !unavailable(glfwGetError(null))) {
                        return window;
                    }
                }
                return NULL;
            } finally {
                glfwSetErrorCallback(probe.previous);
            }
        }
    }

    private static boolean unavailable(int error) {
        return error == GLFW_VERSION_UNAVAILABLE || error == GLFW_FORMAT_UNAVAILABLE;
    }

    /** GLFW reports a rejected version before createWindow returns. Forward real errors and the last failure. */
    private static final class ContextProbe extends GLFWErrorCallback {
        private final Thread owner = Thread.currentThread();
        private GLFWErrorCallback previous;
        private boolean canRetry;

        @Override
        public void invoke(int error, long description) {
            if (Thread.currentThread() == owner && canRetry && unavailable(error)) return;
            if (previous != null) previous.invoke(error, description);
        }
    }

    /** GLFW may grant a newer context than requested. Never retain a previous context's capabilities. */
    public static DesktopGlProfile current() {
        var capabilities = GL.getCapabilities();
        if (capabilities.OpenGL41) return GL_41;
        if (capabilities.OpenGL40) return GL_40;
        if (capabilities.OpenGL33) return GL_33;
        throw new IllegalStateException("OpenGGF requires OpenGL 3.3 or later");
    }

    /**
     * The bundled 410 programs use the 330 feature set. Change just their leading
     * directive on older drivers. User presets declare their own minimum separately.
     */
    public String builtInSource(String source) {
        if (this == GL_41 || !source.startsWith(GL_41.directive)) return source;
        return directive + source.substring(GL_41.directive.length());
    }
}
