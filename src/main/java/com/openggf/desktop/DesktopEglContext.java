package com.openggf.desktop;

import com.openggf.platform.gl.GlAside;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.Library;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.NativeResource;
import org.lwjgl.system.SharedLibrary;

import java.nio.IntBuffer;

import static org.lwjgl.system.JNI.invokeI;
import static org.lwjgl.system.JNI.invokePI;
import static org.lwjgl.system.JNI.invokePPI;
import static org.lwjgl.system.JNI.invokePPP;
import static org.lwjgl.system.JNI.invokePPPI;
import static org.lwjgl.system.JNI.invokePPPP;
import static org.lwjgl.system.JNI.invokePPPPI;
import static org.lwjgl.system.JNI.invokePPPPP;
import static org.lwjgl.system.MemoryUtil.NULL;
import static org.lwjgl.system.MemoryUtil.memAddress;

/**
 * A Mesa surfaceless pbuffer for the Linux worker and offscreen capture.
 * The default framebuffer supports GL_BACK readback. Never connect to a
 * display server or fall back to a window when EGL creation fails.
 */
final class DesktopEglContext implements NativeResource {
    private static final int EGL_PLATFORM_SURFACELESS_MESA = 0x31DD;
    private static final int EGL_NONE = 0x3038;
    private static final int EGL_BAD_MATCH = 0x3009;
    private static final int EGL_SURFACE_TYPE = 0x3033, EGL_PBUFFER_BIT = 0x0001;
    private static final int EGL_RENDERABLE_TYPE = 0x3040, EGL_OPENGL_BIT = 0x0008;
    private static final int EGL_RED_SIZE = 0x3024, EGL_GREEN_SIZE = 0x3023, EGL_BLUE_SIZE = 0x3022,
            EGL_ALPHA_SIZE = 0x3021, EGL_DEPTH_SIZE = 0x3025, EGL_STENCIL_SIZE = 0x3026;
    private static final int EGL_WIDTH = 0x3057, EGL_HEIGHT = 0x3056;
    private static final int EGL_OPENGL_API = 0x30A2;
    private static final int EGL_OPENGL_ES_API = 0x30A0, EGL_OPENGL_ES3_BIT = 0x0040;
    private static final int EGL_CONTEXT_MAJOR_VERSION = 0x3098, EGL_CONTEXT_MINOR_VERSION = 0x30FB,
            EGL_CONTEXT_OPENGL_PROFILE_MASK = 0x30FD, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT = 0x1;

    private static final ThreadLocal<DesktopEglContext> CURRENT = new ThreadLocal<>();

    private final SharedLibrary egl;
    private final long display;
    private final long surface;
    private final long context;
    private final long config;
    private final int api;
    /** What the context was asked for. */
    private int[] attributes;

    /** The one that this thread draws with, or null. */
    static DesktopEglContext current() {
        return CURRENT.get();
    }

    static DesktopEglContext create(int width, int height, boolean coreProfile, boolean embedded) {
        SharedLibrary egl = Library.loadNative(DesktopEglContext.class, "org.lwjgl.egl", "libEGL.so.1");
        try {
            return new DesktopEglContext(egl, width, height, coreProfile, embedded);
        } catch (RuntimeException | Error failure) {
            egl.free();
            throw failure;
        }
    }

    private DesktopEglContext(SharedLibrary egl, int width, int height, boolean coreProfile, boolean embedded) {
        this.egl = egl;
        long getPlatformDisplay = function("eglGetPlatformDisplay");
        display = invokePPP(EGL_PLATFORM_SURFACELESS_MESA, NULL, NULL, getPlatformDisplay);
        if (display == NULL) throw failure("eglGetPlatformDisplay(surfaceless)");
        api = embedded ? EGL_OPENGL_ES_API : EGL_OPENGL_API;
        long surfaceHandle = NULL, contextHandle = NULL, configHandle;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer major = stack.mallocInt(1), minor = stack.mallocInt(1);
            if (invokePPPI(display, memAddress(major), memAddress(minor), function("eglInitialize")) == 0)
                throw failure("eglInitialize");
            if (invokeI(api, function("eglBindAPI")) == 0) throw failure("eglBindAPI");
            IntBuffer configAttributes = stack.ints(EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
                    EGL_RENDERABLE_TYPE, embedded ? EGL_OPENGL_ES3_BIT : EGL_OPENGL_BIT, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8,
                    EGL_ALPHA_SIZE, 8, EGL_DEPTH_SIZE, 24, EGL_STENCIL_SIZE, 8, EGL_NONE);
            PointerBuffer config = stack.mallocPointer(1);
            IntBuffer count = stack.mallocInt(1);
            if (invokePPPPI(display, memAddress(configAttributes), memAddress(config), 1, memAddress(count),
                    function("eglChooseConfig")) == 0 || count.get(0) < 1) throw failure("eglChooseConfig(pbuffer)");
            configHandle = config.get(0);
            surfaceHandle = invokePPPP(display, configHandle,
                    memAddress(stack.ints(EGL_WIDTH, width, EGL_HEIGHT, height, EGL_NONE)),
                    function("eglCreatePbufferSurface"));
            if (surfaceHandle == NULL) throw failure("eglCreatePbufferSurface");
            if (embedded) {
                contextHandle = createContext(configHandle, NULL, EGL_CONTEXT_MAJOR_VERSION, 3, EGL_CONTEXT_MINOR_VERSION, 0, EGL_NONE);
            } else if (coreProfile) {
                // EGL may return exactly the requested version, even on a newer driver.
                for (DesktopGlProfile profile : DesktopGlProfile.REQUEST_ORDER) {
                    contextHandle = createContext(configHandle, NULL, EGL_CONTEXT_MAJOR_VERSION, profile.major(),
                            EGL_CONTEXT_MINOR_VERSION, profile.minor(),
                            EGL_CONTEXT_OPENGL_PROFILE_MASK, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT, EGL_NONE);
                    if (contextHandle != NULL || profile == DesktopGlProfile.MINIMUM) break;
                    int error = invokeI(function("eglGetError"));
                    if (error != EGL_BAD_MATCH) throw failure("eglCreateContext", error);
                }
            } else {
                contextHandle = createContext(configHandle, NULL, EGL_CONTEXT_MAJOR_VERSION, 2, EGL_CONTEXT_MINOR_VERSION, 1, EGL_NONE);
            }
            if (contextHandle == NULL) throw failure("eglCreateContext");
            if (invokePPPPI(display, surfaceHandle, surfaceHandle, contextHandle, function("eglMakeCurrent")) == 0)
                throw failure("eglMakeCurrent");
        } catch (RuntimeException | Error failure) {
            if (contextHandle != NULL) invokePPI(display, contextHandle, function("eglDestroyContext"));
            if (surfaceHandle != NULL) invokePPI(display, surfaceHandle, function("eglDestroySurface"));
            invokePI(display, function("eglTerminate"));
            throw failure;
        }
        surface = surfaceHandle;
        context = contextHandle;
        config = configHandle;
        CURRENT.set(this);
    }

    private long createContext(long config, long shared, int... attributes) {
        this.attributes = attributes;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            return invokePPPPP(display, config, shared, memAddress(stack.ints(attributes)), function("eglCreateContext"));
        }
    }

    /** Another context that shares its objects with this one. It draws on no surface. */
    DesktopAside aside() {
        long other = createContext(config, context, attributes);
        if (other == NULL) throw failure("eglCreateContext(shared)");
        return new DesktopAside() {
            @Override void makeCurrent(boolean here) {
                // Which API a thread means is its own affair.
                if (here) invokeI(api, function("eglBindAPI"));
                if (invokePPPPI(display, NULL, NULL, here ? other : NULL, function("eglMakeCurrent")) == 0) throw failure("eglMakeCurrent(shared)");
                if (here) return;
                invokePPI(display, other, function("eglDestroyContext"));
                invokeI(function("eglReleaseThread"));
            }
        };
    }

    @Override
    public void free() {
        GlAside.closeAll();
        CURRENT.remove();
        try {
            invokePPPPI(display, NULL, NULL, NULL, function("eglMakeCurrent"));
            invokePPI(display, context, function("eglDestroyContext"));
            invokePPI(display, surface, function("eglDestroySurface"));
            invokePI(display, function("eglTerminate"));
        } finally {
            egl.free();
        }
    }

    private long function(String name) {
        long address = egl.getFunctionAddress(name);
        if (address == NULL) throw new IllegalStateException("Surfaceless EGL lacks " + name);
        return address;
    }

    private IllegalStateException failure(String step) {
        return failure(step, invokeI(function("eglGetError")));
    }

    private static IllegalStateException failure(String step, int error) {
        return new IllegalStateException("Surfaceless EGL " + step + " failed (0x"
                + Integer.toHexString(error) + "); no display fallback is used");
    }
}
