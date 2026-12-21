package com.openggf.android;

import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;
import static com.openggf.SceneTimingLoop.HEIGHT;
import static com.openggf.SceneTimingLoop.WIDTH;

import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import com.openggf.platform.gl.GL;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

/** Off-screen GLES 3 target for the example APK comparison. No window, compositor or vsync. */
public final class SceneTestSurface implements AutoCloseable {
    private final EGLDisplay display;
    private final EGLContext context;
    private final EGLSurface surface;
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4);

    public SceneTestSurface() {
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        check(display != EGL_NO_DISPLAY && eglInitialize(display, null, 0, null, 0));
        int[] attributes = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE};
        var configs = new EGLConfig[1];
        int[] count = new int[1];
        check(eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] == 1);
        context = eglCreateContext(display, configs[0], EGL_NO_CONTEXT,
                new int[]{EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
        check(context != EGL_NO_CONTEXT);
        surface = eglCreatePbufferSurface(display, configs[0],
                new int[]{EGL_WIDTH, WIDTH, EGL_HEIGHT, HEIGHT, EGL_NONE}, 0);
        check(surface != EGL_NO_SURFACE && eglMakeCurrent(display, surface, surface, context));
        GL.install(new AndroidGlDriver());
        glViewport(0, 0, WIDTH, HEIGHT);
        glClearColor(0, 0, 0, 1);
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("EGL error " + eglGetError());
    }

    public void sample(CRC32 crc) {
        pixels.clear();
        glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        pixels.rewind();
        crc.update(pixels);
    }

    /** Both placements could draw upside down and still agree. Check a known image first. */
    public void checkOrientation() {
        pixels.clear();
        glReadPixels(0, HEIGHT - 2, 1, 2, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        checkGl();
        // GL reads the lower blue pixel first, then the top red one, in RGBA order.
        if (pixels.getInt(0) != 0x0000FFFF || pixels.getInt(4) != 0xFF0000FF) {
            throw new AssertionError("Incorrect scene orientation or colour");
        }
    }

    public void checkGl() {
        int error = glGetError();
        if (error != GL_NO_ERROR) throw new IllegalStateException("GL error " + error);
    }

    @Override public void close() {
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        eglDestroySurface(display, surface);
        eglDestroyContext(display, context);
        eglTerminate(display);
    }
}
