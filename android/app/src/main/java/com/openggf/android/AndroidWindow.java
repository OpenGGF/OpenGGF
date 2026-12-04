package com.openggf.android;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;

import com.openggf.control.TextInputSession;
import com.openggf.platform.HostWindow;
import com.openggf.platform.gl.GL;

import java.util.function.Consumer;
import java.util.function.Supplier;

import static android.opengl.EGL14.*;

final class AndroidWindow implements HostWindow {
    private static final int EGL_OPENGL_ES3_BIT = 0x0040;

    private final AndroidSession session;
    private final Context context;
    private final Events events;
    private EGLDisplay display = EGL_NO_DISPLAY;
    private EGLContext eglContext = EGL_NO_CONTEXT;
    private EGLSurface parking = EGL_NO_SURFACE;
    private EGLSurface window = EGL_NO_SURFACE;
    private EGLConfig config;
    private AndroidSession.Drawable drawable;
    private Size size;
    private Insets insets = Insets.NONE;
    private Output output = new Output(0, 0);
    private int interval = 1;
    private boolean focused = true;
    private boolean closing;
    private RuntimeException presentationFailure;

    AndroidWindow(AndroidSession session, Context context, Events events) {
        this.session = session;
        this.context = context;
        this.events = events;
        try {
            initializeEgl();
            attach(session.claim(true));
            GL.install(new AndroidGlDriver());
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private void initializeEgl() {
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        require(display != EGL_NO_DISPLAY, "get display");
        int[] version = new int[2];
        require(eglInitialize(display, version, 0, version, 1), "initialize");
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        int[] flags = {
            EGL_SURFACE_TYPE, EGL_WINDOW_BIT | EGL_PBUFFER_BIT,
            EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
            EGL_DEPTH_SIZE, 24, EGL_STENCIL_SIZE, 8, EGL_NONE
        };
        require(eglChooseConfig(display, flags, 0, configs, 0, configs.length, count, 0)
                && count[0] != 0, "select an RGBA8 depth/stencil configuration");
        config = configs[0];
        eglContext = eglCreateContext(display, config, EGL_NO_CONTEXT,
                new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
        require(eglContext != EGL_NO_CONTEXT, "create OpenGL ES 3 context");
        parking = eglCreatePbufferSurface(display, config,
                new int[] {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, 0);
        require(parking != EGL_NO_SURFACE, "create the retained context surface");
    }

    private void attach(AndroidSession.Drawable next) {
        window = eglCreateWindowSurface(display, config, next.surface(), new int[] {EGL_NONE}, 0);
        require(window != EGL_NO_SURFACE, "create game surface");
        makeCurrent(window);
        drawState(next);
        require(eglSwapInterval(display, interval), "set swap interval");
    }

    private void drawState(AndroidSession.Drawable next) {
        drawable = next;
        size = next.size();
        insets = next.insets();
        output = new Output(output.epoch() + 1, next.refresh());
    }

    private void park() {
        try {
            makeCurrent(parking);
        } finally {
            eglDestroySurface(display, window);
            window = EGL_NO_SURFACE;
            drawable = null;
            session.release();
        }
        events.lifecycle(Lifecycle.SURFACE_LOST);
    }

    private void makeCurrent(EGLSurface target) {
        require(eglMakeCurrent(display, target, target, eglContext), "make the EGL context current");
    }

    @Override public Size size() { return size; }
    @Override public Size framebufferSize() { return size; }
    @Override public boolean edgeToEdge() { return true; }
    @Override public double pixelsPerMillimetre() { return drawable == null ? 0 : drawable.pixelsPerMillimetre(); }
    @Override public Insets safeArea() { return insets; }
    @Override public Output output() { return output; }
    @Override public void requestFrameRate(double hz) { session.requestFrameRate(hz); }
    @Override public boolean focused() { return focused; }

    @Override public void pollEvents() {
        if (presentationFailure != null) throw presentationFailure;
        var next = session.current();
        if (drawable != null && (next == null || drawable.surface() != next.surface())) park();
        if (drawable == null) {
            next = session.claim(false);
            if (next != null) {
                attach(next);
                events.lifecycle(Lifecycle.SURFACE_REGAINED);
            }
        } else if (next != drawable) {
            boolean changed = !size.equals(next.size()) || !insets.equals(next.insets());
            drawState(next);
            if (changed) events.resized(size.width(), size.height());
        }

        for (Consumer<Events> event; (event = session.events.poll()) != null;) {
            event.accept(dispatch);
        }
    }

    private final Events dispatch = new Events() {
        @Override public void focused(boolean next) { focused = next; events.focused(next); }
        @Override public void lifecycle(Lifecycle event) { events.lifecycle(event); }
        @Override public void backRequested() { events.backRequested(); }
        @Override public void key(int key, int action, int modifiers) { events.key(key, action, modifiers); }
        @Override public void character(int cp) { events.character(cp); }
        @Override public void composition(com.openggf.control.Composition value) { events.composition(value); }
        @Override public void malformedComposition() { events.malformedComposition(); }
        @Override public void touch(int id, TouchAction action, double x, double y) { events.touch(id, action, x, y); }
    };

    @Override public void swapBuffers() {
        if (window == EGL_NO_SURFACE || eglSwapBuffers(display, window)) return;
        int error = eglGetError();
        if (error == EGL_CONTEXT_LOST) {
            presentationFailure = eglFailure("present the game", error);
            events.lifecycle(Lifecycle.CONTEXT_LOST);
            return;
        } else if (error == EGL_BAD_SURFACE || error == EGL_BAD_NATIVE_WINDOW) {
            // The UI can withdraw its surface between polling and swap.
            var next = session.current();
            if (next == null || drawable.surface() != next.surface()) {
                park();
                return;
            }
        }
        throw eglFailure("present the game", error);
    }

    @Override public void swapInterval(int next) {
        interval = Math.max(0, next);
        if (window != EGL_NO_SURFACE) require(eglSwapInterval(display, interval), "set swap interval");
    }

    @Override public boolean shouldClose() { return closing; }
    @Override public void requestExit() { closing = true; }

    @Override public String readClipboard() {
        var clipboard = context.getSystemService(ClipboardManager.class);
        var clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) return null;
        var text = clip.getItemAt(0).getText();
        return text == null ? null : text.toString();
    }

    @Override public boolean writeClipboard(String text) {
        context.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("OpenGGF", text));
        return true;
    }

    @Override public TextInputSession.NativeHost textInput(Supplier<TextViewport> viewport) {
        return new TextInputSession.NativeHost() {
            @Override public void editing(boolean editing) {
                session.withActivity(activity -> activity.editText(editing));
            }
            @Override public void reset() { session.withActivity(MainActivity::resetComposition); }
            @Override public void caretRectangle(int x, int y, int width, int height) {
                TextViewport view = viewport.get();
                if (view == null || view.logicalWidth() <= 0 || view.logicalHeight() <= 0) return;
                float sx = view.width() / (float) view.logicalWidth();
                float sy = view.height() / (float) view.logicalHeight();
                float left = view.x() + x * sx;
                float top = size.height() - view.y() - view.height() + y * sy;
                session.withActivity(activity -> activity.caret(left, top, height * sy));
            }
        };
    }

    @Override public void close() {
        try {
            if (display != EGL_NO_DISPLAY) {
                eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
                if (window != EGL_NO_SURFACE) eglDestroySurface(display, window);
                if (parking != EGL_NO_SURFACE) eglDestroySurface(display, parking);
                if (eglContext != EGL_NO_CONTEXT) eglDestroyContext(display, eglContext);
                eglTerminate(display);
                eglReleaseThread();
                display = EGL_NO_DISPLAY;
            }
        } finally {
            session.release();
        }
    }

    private static void require(boolean success, String operation) {
        if (!success) throw eglFailure(operation, eglGetError());
    }

    private static IllegalStateException eglFailure(String operation, int error) {
        return new IllegalStateException("Could not " + operation + " (EGL 0x"
                + Integer.toHexString(error) + "). Reopen OpenGGF to start a new session.");
    }
}
