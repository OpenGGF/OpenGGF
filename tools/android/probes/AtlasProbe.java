// Android Performance Win, January 2027. No ROM, window, game loop or audio.
// A private ES 3 pbuffer runs the release GLES driver against synthetic 4-bit tiles.
package com.openggf.graphics;

import com.openggf.android.CostProbe;
import com.openggf.level.Pattern;
import com.openggf.level.render.DynamicPatternBank;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.platform.gl.GlesState;

import android.opengl.EGLConfig;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.List;

import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;

public final class AtlasProbe extends CostProbe {
    @Override protected void exercise() {
        var display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        if (!eglInitialize(display, null, 0, null, 0)) throw new AssertionError("eglInitialize");
        var context = EGL_NO_CONTEXT;
        var surface = EGL_NO_SURFACE;
        try {
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            int[] config = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, 0x40, EGL_NONE};
            if (!eglChooseConfig(display, config, 0, configs, 0, 1, count, 0) || count[0] == 0)
                throw new AssertionError("No ES 3 pbuffer");
            context = eglCreateContext(display, configs[0], EGL_NO_CONTEXT,
                    new int[]{EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
            surface = eglCreatePbufferSurface(display, configs[0],
                    new int[]{EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, 0);
            if (!eglMakeCurrent(display, surface, surface, context)) throw new AssertionError("eglMakeCurrent");
            line("GLES " + glGetString(GL_RENDERER) + " " + glGetString(GL_VERSION));

            // The release APK contains the Android host, the portable compile jar does not.
            var ctor = Class.forName("com.openggf.android.AndroidGlDriver").getDeclaredConstructor();
            ctor.setAccessible(true);
            var driver = (GlDriver) ctor.newInstance();
            for (boolean previous : new boolean[]{true, false}) {
                String name = previous ? "atlas-previous" : "atlas-current";
                int[] traffic = new int[2];
                GlDriver counted = (GlDriver) Proxy.newProxyInstance(GlDriver.class.getClassLoader(),
                        new Class<?>[]{GlDriver.class}, (proxy, method, args) -> {
                            if (method.getName().equals("glTexSubImage2D")) {
                                traffic[0]++;
                                traffic[1] += (int) args[4] * (int) args[5]; // R8
                            }
                            return method.invoke(driver, args);
                        });
                // Count the actual calls downstream of GlesState and read every tile back.
                try (Trial trial = new Trial(counted, previous)) {
                    traffic[0] = traffic[1] = 0;
                    trial.run(64, true);
                    line("UPLOAD " + name + " frames=64 calls=" + traffic[0] + " bytes=" + traffic[1]);
                }
                // The proxy and per-frame readback stay out of the timed rounds.
                try (Trial trial = new Trial(driver, previous)) {
                    measure(name, 128, 4, 7, n -> trial.run(n, false));
                }
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        } finally {
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
            if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface);
            if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
            eglTerminate(display);
        }
    }

    private static final class Trial implements AutoCloseable {
        static final int TILES = 16, WIDTH = 128, HEIGHT = 32;
        final GraphicsManager graphics = new GraphicsManager();
        final PatternAtlas atlas = new PatternAtlas(WIDTH, HEIGHT);
        final DynamicPatternBank bank = new DynamicPatternBank(16, TILES);
        final Pattern[] source = new Pattern[8 * TILES];
        final SpritePresentation.PatternVersion[] frozen = new SpritePresentation.PatternVersion[source.length];
        final ByteBuffer pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4);
        final int[] fbo = new int[1];
        final boolean previous;

        Trial(GlDriver driver, boolean previous) {
            this.previous = previous;
            GL.install(new GlesState(driver));
            atlas.init();
            graphics.installLevelAtlas(atlas);
            graphics.setGlInitialized(true);
            bank.ensureCached(graphics);
            byte[] data = new byte[64];
            for (int i = 0; i < source.length; i++) {
                var tile = source[i] = new Pattern();
                for (int j = 0; j < 64; j++) tile.setPixel(j & 7, j >> 3, colour(i / TILES, i % TILES, j));
                tile.copyInto(data, 0);
                frozen[i] = SpritePresentation.patternVersion(data);
            }
            load(0);
            restore(0);
            glGenFramebuffers(1, fbo, 0);
            glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, atlas.getTextureId(), 0);
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new AssertionError("R8 framebuffer");
            check(0);
        }

        static byte colour(int pose, int tile, int j) {
            // Keep four tiles constant in the same contiguous load.
            return (byte) (((tile < 12 ? pose : 0) + tile * 7 + j * 3) & 15);
        }

        void load(int pose) {
            bank.applyRequests(List.of(new TileLoadRequest(TILES * pose, TILES, 0)), source);
        }

        void restore(int pose) {
            graphics.beginPatternAtlasBatch();
            try {
                for (int i = 0; i < TILES; i++) graphics.restoreFrozenPattern(frozen[pose * TILES + i], 16 + i);
            } finally {
                graphics.endPatternAtlasBatch();
            }
        }

        long run(int frames, boolean verifyEveryFrame) {
            long digest = 1;
            for (int frame = 1; frame <= frames; frame++) {
                int pose = (frame / 4) & 7;
                boolean change = frame % 4 == 0;
                SpritePresentation.prepare(graphics, 0, 0, () -> { if (change) load(pose); }, d -> null);
                int shown = previous ? ((frame - 1) / 4) & 7 : pose;
                restore(shown);
                // One synchronising read per timed round. This is not a display or GPU timer.
                if (verifyEveryFrame || frame == frames) digest = 31 * digest + check(shown);
            }
            return digest;
        }

        long check(int shown) {
            pixels.clear();
            glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            int error = glGetError();
            if (error != GL_NO_ERROR) throw new AssertionError("GL error " + error);
            long hash = 1;
            for (int i = 0; i < TILES; i++) {
                var e = atlas.getEntry(16 + i);
                for (int j = 0; j < 64; j++) {
                    int x = e.tileX() * 8 + (j & 7), y = e.tileY() * 8 + (j >> 3);
                    byte value = pixels.get(4 * (y * WIDTH + x));
                    if (value != colour(shown, i, j)) throw new AssertionError("pose " + shown + " tile " + i);
                    hash = 31 * hash + value;
                }
            }
            return hash;
        }

        @Override public void close() {
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glDeleteFramebuffers(1, fbo, 0);
            atlas.cleanup();
        }
    }
}
