package com.openggf.android;

import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.os.Process;

import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlAside;

import static android.opengl.EGL14.*;

/**
 * An OpenGL ES 3 context whose default framebuffer is a pbuffer of the requested size.
 * Only an isolated worker opens one; the player always renders to its window surface.
 * The context stays current on the opening thread until close.
 */
final class OffscreenEgl implements AutoCloseable {
    private static final int EGL_OPENGL_ES3_BIT = 0x0040;

    private EGLDisplay display = EGL_NO_DISPLAY;
    private EGLContext context = EGL_NO_CONTEXT;
    private EGLSurface surface = EGL_NO_SURFACE;

    private OffscreenEgl() { }

    static OffscreenEgl open(int width, int height) {
        if (!Process.isIsolated()) throw new SecurityException("Offscreen games run only in an isolated session");
        if (width <= 0 || height <= 0 || width > 4096 || height > 4096) {
            throw new IllegalArgumentException("Unsupported offscreen size");
        }
        var egl = new OffscreenEgl();
        try {
            egl.initialize(width, height);
            GL.install(new AndroidGlDriver());
            return egl;
        } catch (RuntimeException | Error failure) {
            egl.close();
            throw failure;
        }
    }

    private void initialize(int width, int height) {
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        require(display != EGL_NO_DISPLAY, "get display");
        int[] version = new int[2];
        require(eglInitialize(display, version, 0, version, 1), "initialize");
        EGLConfig config = chooseConfig();
        context = eglCreateContext(display, config, EGL_NO_CONTEXT,
                new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
        require(context != EGL_NO_CONTEXT, "create OpenGL ES 3 context");
        surface = eglCreatePbufferSurface(display, config,
                new int[] {EGL_WIDTH, width, EGL_HEIGHT, height, EGL_NONE}, 0);
        require(surface != EGL_NO_SURFACE, "create the offscreen surface");
        require(eglMakeCurrent(display, surface, surface, context), "make the offscreen context current");
    }

    private EGLConfig chooseConfig() {
        EGLConfig[] configs = new EGLConfig[64];
        int[] count = new int[1];
        int[] flags = {
            EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
            EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL_COLOR_BUFFER_TYPE, EGL_RGB_BUFFER,
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
            EGL_STENCIL_SIZE, 8, EGL_SAMPLE_BUFFERS, 0, EGL_SAMPLES, 0,
            EGL_CONFIG_CAVEAT, EGL_NONE, EGL_NONE
        };
        require(eglChooseConfig(display, flags, 0, configs, 0, configs.length, count, 0),
                "query OpenGL ES 3 configurations");
        int[] value = new int[1];
        EGLConfig best = null;
        int bestDepth = -1;
        for (int i = 0; i < Math.min(count[0], configs.length); i++) {
            EGLConfig candidate = configs[i];
            if (attribute(candidate, EGL_RED_SIZE, value) != 8 || attribute(candidate, EGL_GREEN_SIZE, value) != 8
                    || attribute(candidate, EGL_BLUE_SIZE, value) != 8 || attribute(candidate, EGL_ALPHA_SIZE, value) != 8
                    || attribute(candidate, EGL_STENCIL_SIZE, value) != 8) continue;
            int depth = attribute(candidate, EGL_DEPTH_SIZE, value);
            if ((depth == 24 || depth == 16 || depth == 0) && depth > bestDepth) {
                best = candidate;
                bestDepth = depth;
                if (depth == 24) break;
            }
        }
        if (best == null) {
            throw new IllegalStateException("OpenGGF requires an OpenGL ES 3 RGBA8 pbuffer with 8 stencil bits.");
        }
        return best;
    }

    private int attribute(EGLConfig config, int name, int[] value) {
        require(eglGetConfigAttrib(display, config, name, value, 0), "read EGL configuration");
        return value[0];
    }

    private static void require(boolean ok, String action) {
        if (!ok) throw new IllegalStateException("EGL failed to " + action + ": 0x" + Integer.toHexString(eglGetError()));
    }

    @Override public void close() {
        if (display == EGL_NO_DISPLAY) return;
        GlAside.closeAll();
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface);
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
        eglTerminate(display);
        eglReleaseThread();
        surface = EGL_NO_SURFACE;
        context = EGL_NO_CONTEXT;
        display = EGL_NO_DISPLAY;
    }
}
