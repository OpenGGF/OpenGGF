package com.openggf.android;

import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;

import com.openggf.platform.gl.GlAside;
import com.openggf.platform.gl.GlDriver;

import java.util.Arrays;

import static android.opengl.EGL14.*;

/** A second context for another thread, which shares its objects with the one that is current on this thread. */
final class AndroidAside implements GlAside.Context {
    private final EGLDisplay display;
    private final EGLContext context;
    private final EGLSurface surface;

    private AndroidAside(EGLDisplay display, EGLContext context, EGLSurface surface) {
        this.display = display;
        this.context = context;
        this.surface = surface;
    }

    static AndroidAside open() {
        EGLDisplay display = eglGetCurrentDisplay();
        EGLContext current = eglGetCurrentContext();
        int[] value = new int[1];
        EGLConfig[] config = new EGLConfig[1];
        if (!eglQueryContext(display, current, EGL_CONFIG_ID, value, 0)
                || !eglChooseConfig(display, new int[] {EGL_CONFIG_ID, value[0], EGL_NONE}, 0, config, 0, 1, value, 0)) return null;
        EGLContext context = eglCreateContext(display, config[0], current, new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
        if (context == EGL_NO_CONTEXT) return null;
        EGLSurface surface = EGL_NO_SURFACE;
        if (!Arrays.asList(eglQueryString(display, EGL_EXTENSIONS).split(" ")).contains("EGL_KHR_surfaceless_context")) {
            surface = eglCreatePbufferSurface(display, config[0], new int[] {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, 0);
            if (surface == EGL_NO_SURFACE) {
                eglDestroyContext(display, context);
                return null;
            }
        }
        return new AndroidAside(display, context, surface);
    }

    @Override public GlDriver enter() {
        if (!eglMakeCurrent(display, surface, surface, context)) {
            throw new IllegalStateException("Could not use a second context (EGL 0x" + Integer.toHexString(eglGetError()) + ")");
        }
        return new AndroidGlDriver();
    }

    @Override public void leave() {
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface);
        eglDestroyContext(display, context);
        eglReleaseThread();
    }
}
