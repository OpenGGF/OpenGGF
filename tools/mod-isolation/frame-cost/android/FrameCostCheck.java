package com.openggf.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.opengl.EGLConfig;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;

import com.openggf.isolation.FrameCost;
import com.openggf.platform.gl.GL;

import static android.opengl.EGL14.*;

/** Test-only player for the paired OpenGGF frame measurement. No media or mod selection. */
public final class FrameCostCheck extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        var result = new Bundle();
        try {
            if (Process.isIsolated()) throw new AssertionError("The control needs the player UID");
            var launcher = IsolatedSessionLauncher.create(getTargetContext());
            var display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
            if (display == EGL_NO_DISPLAY || !eglInitialize(display, new int[2], 0, new int[2], 0)) {
                throw new AssertionError("EGL unavailable");
            }
            try {
                var configs = new EGLConfig[1];
                int[] count = new int[1];
                int[] properties = { EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, 0x0040,
                        EGL_COLOR_BUFFER_TYPE, EGL_RGB_BUFFER, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8,
                        EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_STENCIL_SIZE, 8, EGL_DEPTH_SIZE, 24,
                        EGL_SAMPLE_BUFFERS, 0,
                        EGL_SAMPLES, 0, EGL_CONFIG_CAVEAT, EGL_NONE, EGL_NONE };
                if (!eglChooseConfig(display, properties, 0, configs, 0, 1, count, 0) || count[0] < 1) {
                    throw new AssertionError("Missing ES 3 RGBA8 pbuffer");
                }
                var context = eglCreateContext(display, configs[0], EGL_NO_CONTEXT,
                        new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
                var surface = eglCreatePbufferSurface(display, configs[0],
                        new int[] {EGL_WIDTH, 320, EGL_HEIGHT, 224, EGL_NONE}, 0);
                try {
                    if (!eglMakeCurrent(display, surface, surface, context)) {
                        throw new AssertionError("Pbuffer unavailable");
                    }
                    GL.install(new AndroidGlDriver());
                    StringBuilder lines = new StringBuilder();
                    try (var session = launcher.launch()) {
                        FrameCost.measure(session, line -> lines.append(line).append('\n'));
                    }
                    result.putString("stream", "\n" + lines + "FRAME_COST_OK\n");
                } finally {
                    eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
                    if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface);
                    if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
                }
            } finally {
                eglTerminate(display);
                eglReleaseThread();
            }
            finish(Activity.RESULT_OK, result);
        } catch (Exception | LinkageError | AssertionError failure) {
            Log.e("FrameCostCheck", "Calibration failed", failure);
            result.putString("stream", "\nFRAME_COST_ERROR " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
