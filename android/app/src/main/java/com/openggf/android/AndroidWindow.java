package com.openggf.android;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.util.Log;

import com.openggf.platform.HostWindow;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlesState;

import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static android.opengl.EGL14.*;

final class AndroidWindow implements HostWindow {
    private static final int EGL_OPENGL_ES3_BIT = 0x0040;

    private final AndroidGlDriver driver = new AndroidGlDriver();
    private GlesState state = new GlesState(driver);
    private final AndroidSession session;
    private final Context context;
    private final Events events;
    private EGLDisplay display = EGL_NO_DISPLAY;
    private EGLContext eglContext = EGL_NO_CONTEXT;
    private EGLSurface parking = EGL_NO_SURFACE;
    private EGLSurface window = EGL_NO_SURFACE;
    private EGLConfig config;
    private AndroidSession.Drawable drawable;
    private AndroidSession.Drawable observed;
    private AndroidSession.Drawable rejected;
    private boolean surfaceAvailable = true;
    private Output output = new Output(0, 0);
    private int interval = 1;
    private boolean asyncSwap;
    private boolean focused = true;
    private RuntimeException presentationFailure;

    AndroidWindow(AndroidSession session, Context context, Events events) {
        this.session = session;
        this.context = context;
        this.events = events;
        try {
            initializeEgl();
            // Shader and renderer initialization use the retained context without claiming the Activity surface.
            makeCurrent(parking);
            GL.install(state);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    // The EGL context survives a replaced surface. Keep its identity and
    // resource names, but observe framebuffer and viewport state afresh.
    private void resetState() {
        state.flushBindings();
        state = new GlesState(driver);
        GL.install(state);
    }

    private void initializeEgl() {
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        require(display != EGL_NO_DISPLAY, "get display");
        int[] version = new int[2];
        require(eglInitialize(display, version, 0, version, 1), "initialize");
        String extensions = eglQueryString(display, EGL_EXTENSIONS);
        boolean surfaceless = extensions != null
                && Arrays.asList(extensions.split(" ")).contains("EGL_KHR_surfaceless_context");
        config = chooseConfig(surfaceless);
        asyncSwap = configValue(config, EGL_MIN_SWAP_INTERVAL, new int[1]) == 0;
        eglContext = eglCreateContext(display, config, EGL_NO_CONTEXT,
                new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
        require(eglContext != EGL_NO_CONTEXT, "create OpenGL ES 3 context");
        if (!surfaceless) {
            parking = eglCreatePbufferSurface(display, config,
                    new int[] {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, 0);
            require(parking != EGL_NO_SURFACE, "create the retained context surface");
        }
    }

    private EGLConfig chooseConfig(boolean surfaceless) {
        EGLConfig[] configs = new EGLConfig[64];
        int[] count = new int[1];
        int[] flags = {
            EGL_SURFACE_TYPE, surfaceless ? EGL_WINDOW_BIT : EGL_WINDOW_BIT | EGL_PBUFFER_BIT,
            EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL_COLOR_BUFFER_TYPE, EGL_RGB_BUFFER,
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
            EGL_STENCIL_SIZE, 8, EGL_SAMPLE_BUFFERS, 0, EGL_SAMPLES, 0,
            EGL_CONFIG_CAVEAT, EGL_NONE, EGL_NONE
        };
        require(eglChooseConfig(display, flags, 0, configs, 0, configs.length, count, 0),
                "query OpenGL ES 3 configurations");
        int[] attribute = new int[1];
        EGLConfig best = null;
        int bestDepth = -1;
        for (int i = 0; i < Math.min(count[0], configs.length); i++) {
            EGLConfig candidate = configs[i];
            if (configValue(candidate, EGL_RED_SIZE, attribute) != 8
                    || configValue(candidate, EGL_GREEN_SIZE, attribute) != 8
                    || configValue(candidate, EGL_BLUE_SIZE, attribute) != 8
                    || configValue(candidate, EGL_ALPHA_SIZE, attribute) != 8
                    || configValue(candidate, EGL_STENCIL_SIZE, attribute) != 8
                    || configValue(candidate, EGL_SAMPLE_BUFFERS, attribute) != 0
                    || configValue(candidate, EGL_SAMPLES, attribute) != 0
                    || configValue(candidate, EGL_CONFIG_CAVEAT, attribute) != EGL_NONE) continue;
            int depth = configValue(candidate, EGL_DEPTH_SIZE, attribute);
            if ((depth == 24 || depth == 16 || depth == 0) && depth > bestDepth) {
                best = candidate;
                bestDepth = depth;
                if (depth == 24) break;
            }
        }
        if (best == null) {
            throw new IllegalStateException("OpenGGF requires an OpenGL ES 3 RGBA8 configuration with 8 stencil bits.");
        }
        return best;
    }

    private int configValue(EGLConfig candidate, int name, int[] value) {
        require(eglGetConfigAttrib(display, candidate, name, value, 0), "read EGL configuration");
        return value[0];
    }

    private void attach(AndroidSession.Drawable next) {
        window = eglCreateWindowSurface(display, config, next.surface(), new int[] {EGL_NONE}, 0);
        if (window == EGL_NO_SURFACE) {
            int error = eglGetError();
            if (badSurface(error)) {
                rejected = next;
                session.release();
                surfaceLost();
                return;
            }
            throw currentFailure("create game surface", error);
        }
        drawable = next;
        if (!eglMakeCurrent(display, window, window, eglContext)) {
            int error = eglGetError();
            if (badSurface(error)) {
                rejected = next;
                park();
                return;
            }
            throw currentFailure("make the game surface current", error);
        }
        resetState();
        applySwapInterval();
        if (drawable == null || presentationFailure != null) return;
        output = new Output(output.epoch() + 1, next.refresh());
        surfaceAvailable = true;
        events.lifecycle(Lifecycle.SURFACE_REGAINED);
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
        surfaceLost();
    }

    private void surfaceLost() {
        if (!surfaceAvailable) return;
        surfaceAvailable = false;
        events.lifecycle(Lifecycle.SURFACE_LOST);
    }

    private void makeCurrent(EGLSurface target) {
        if (!eglMakeCurrent(display, target, target, eglContext)) {
            throw currentFailure("make the retained EGL context current", eglGetError());
        }
    }

    private RuntimeException currentFailure(String operation, int error) {
        if (error == EGL_CONTEXT_LOST) {
            contextLost(operation);
            return presentationFailure;
        }
        return eglFailure(operation, error);
    }

    private void contextLost(String operation) {
        if (presentationFailure == null) {
            presentationFailure = eglFailure(operation, EGL_CONTEXT_LOST);
            events.lifecycle(Lifecycle.CONTEXT_LOST);
        }
    }

    private AndroidSession.Drawable metrics() {
        return drawable == null ? session.current() : drawable;
    }

    @Override public Size size() { return metrics().size(); }
    @Override public Size framebufferSize() { return size(); }
    @Override public boolean edgeToEdge() { return true; }
    @Override public double pixelsPerMillimetre() { return metrics().pixelsPerMillimetre(); }
    @Override public Insets safeArea() { return metrics().insets(); }
    @Override public Output output() { return output; }
    @Override public void requestFrameRate(double hz) { session.requestFrameRate(hz); }
    @Override public boolean focused() { return focused; }

    @Override public void pollEvents() {
        if (presentationFailure != null) throw presentationFailure;
        var next = session.current();
        observed = next;
        if (rejected != next) rejected = null;
        if (drawable != null && drawable.surface() != next.surface()) park();
        if (drawable == null) {
            if (next != rejected && session.claim(next)) attach(next);
            else surfaceLost();
        } else if (next != drawable) {
            boolean resized = !drawable.size().equals(next.size()) || !drawable.insets().equals(next.insets());
            if (Double.compare(drawable.refresh(), next.refresh()) != 0) {
                output = new Output(output.epoch() + 1, next.refresh());
            }
            drawable = next;
            if (resized) {
                resetState();
                events.resized(next.size().width(), next.size().height());
            }
        }

        for (Consumer<Events> event; (event = session.nextEvent()) != null;) {
            event.accept(dispatch);
        }
    }

    private final Events dispatch = new Events() {
        @Override public void focused(boolean next) { focused = next; events.focused(next); }
        @Override public void lifecycle(Lifecycle event) {
            if (event == Lifecycle.RESUME) session.host.audioFocus.resume();
            events.lifecycle(event);
            // The engine pauses its own device first, retaining its queue. A hub preview
            // may still be open on its worker, even if its ROM only finishes loading now.
            if (event == Lifecycle.PAUSE) session.host.audioFocus.suspend();
        }
        @Override public void backRequested() { events.backRequested(); }
        @Override public void key(int key, int action, int modifiers) { events.key(key, action, modifiers); }
        @Override public void character(int cp) { events.character(cp); }
        @Override public void composition(com.openggf.platform.text.Composition value) { events.composition(value); }
        @Override public void malformedComposition() { events.malformedComposition(); }
        @Override public void touch(int id, TouchAction action, double x, double y) { events.touch(id, action, x, y); }
    };

    @Override public void waitWhileSuspended() {
        // A context loss reported during the last poll must reach the engine even without a UI event.
        if (presentationFailure == null) session.waitForWork(observed);
    }

    @Override public void swapBuffers() {
        if (presentationFailure != null || window == EGL_NO_SURFACE) return;
        if (eglSwapBuffers(display, window)) {
            session.presented();
            return;
        }
        int error = eglGetError();
        if (error == EGL_CONTEXT_LOST) {
            contextLost("present the game");
        } else if (badSurface(error)) {
            rejected = drawable;
            park();
        } else {
            throw eglFailure("present the game", error);
        }
    }

    @Override public boolean supportsAsyncSwap() { return asyncSwap; }

    @Override public void swapInterval(int next) {
        interval = Math.max(0, next);
        if (presentationFailure == null && window != EGL_NO_SURFACE) applySwapInterval();
    }

    private void applySwapInterval() {
        if (eglSwapInterval(display, interval)) return;
        int error = eglGetError();
        if (error == EGL_CONTEXT_LOST) {
            contextLost("set swap interval");
        } else if (badSurface(error)) {
            rejected = drawable;
            park();
        } else {
            if (interval == 0) {
                asyncSwap = false;
                interval = 1;
            }
            Log.w("OpenGGF", "Could not set swap interval (EGL 0x" + Integer.toHexString(error) + ")");
        }
    }

    private static boolean badSurface(int error) {
        return error == EGL_BAD_SURFACE || error == EGL_BAD_NATIVE_WINDOW;
    }

    @Override public boolean shouldClose() { return session.exitRequested(); }
    @Override public void requestExit() { session.requestExit(); }

    @Override public String readClipboard() {
        try {
            var clipboard = context.getSystemService(ClipboardManager.class);
            if (clipboard == null) return null;
            var clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            var text = clip.getItemAt(0).getText();
            return text == null ? null : text.toString();
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    @Override public boolean writeClipboard(String text) {
        try {
            var clipboard = context.getSystemService(ClipboardManager.class);
            if (clipboard == null) return false;
            clipboard.setPrimaryClip(ClipData.newPlainText("OpenGGF", text));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    @Override public TextInput textInput(Supplier<TextViewport> viewport) {
        return new TextInput() {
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
                float top = size().height() - view.y() - view.height() + y * sy;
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
