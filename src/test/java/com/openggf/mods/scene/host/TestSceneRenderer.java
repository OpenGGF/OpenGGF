package com.openggf.mods.scene.host;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.platform.memory.MemoryUtil;
import com.openggf.tools.PresentationOffscreenTestContext;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

/** Exercise the actual shader and GL driver on both desktop GL and ES. */
class TestSceneRenderer {
    private static final int W = 64, H = 40;
    private static final SceneDraw PLAIN = SceneDraw.plain();
    private final SceneRenderer renderer = new SceneRenderer();
    private PresentationOffscreenTestContext context;
    private GlDriver driver;
    private GlDriver calls;

    @BeforeEach void open() throws Exception {
        context = PresentationOffscreenTestContext.openConfigured(W, H, CORE_41);
        driver = GL.driver();
        renderer.init();
        calls = mock(GlDriver.class, delegatesTo(driver));
        GL.install(calls);
        glViewport(0, 0, W, H);
        glClearColor(0, 0, 0, 1);
    }

    @AfterEach void close() {
        if (context == null) return;
        try (var owned = context) {
            GL.install(driver);
            renderer.cleanup();
        }
    }

    private ByteBuffer render(RecordingCanvas canvas) {
        glClear(GL_COLOR_BUFFER_BIT);
        renderer.render(canvas.ops(), OrthoMatrix.ortho2D(0, W, 0, H), W, H, new int[] {0, 0, W, H});
        ByteBuffer pixels = MemoryUtil.memAlloc(W * H * 4);
        glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        assertEquals(GL_NO_ERROR, glGetError());
        return pixels;
    }

    private static int rgb(ByteBuffer pixels, int x, int y) {
        int i = ((H - 1 - y) * W + x) * 4;
        return (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | (pixels.get(i + 2) & 255);
    }

    @Test void hundredsOfClippedFillsTilesAndGlyphsShareOneUploadAndDraw() {
        var font = SceneFontAtlas.load();
        assertNotNull(font);
        var canvas = new RecordingCanvas(W, H, font);
        var red = new SceneImage(1, 1, new int[] {0xFFFF0000});
        var blue = new SceneImage(1, 1, new int[] {0xFF0000FF});
        canvas.clip(4, 3, 56, 30);
        canvas.fill(0, 0, W, H, 0xFF448822);
        for (int i = 0; i < 512; i++) {
            canvas.clip(4, 3, 56, 30);
            canvas.draw(i % 2 == 0 ? red : blue, i % W, 4 + i / W);
        }
        canvas.text("Ab3", 10, 15, -1);
        var first = canvas.ops().getFirst();
        first.clip()[0] = 30;
        assertArrayEquals(new int[] {4, 3, 56, 30}, first.clip());

        ByteBuffer pixels = render(canvas);
        verify(calls).glGenTextures();
        verify(calls, times(2)).glBindTexture(eq(GL_TEXTURE_2D), anyInt()); // page, then unbind
        verify(calls).glBufferData(eq(GL_ARRAY_BUFFER), any(FloatBuffer.class), eq(GL_DYNAMIC_DRAW));
        verify(calls).glDrawArrays(GL_TRIANGLES, 0, canvas.ops().size() * 6);
        verify(calls).glDrawArrays(anyInt(), anyInt(), anyInt());
        verify(calls).glScissor(4, H - 3 - 30, 56, 30);
        verify(calls).glDisable(GL_SCISSOR_TEST);
        assertEquals(0, rgb(pixels, 3, 4));
        assertEquals(0x448822, rgb(pixels, 4, 3));
        assertEquals(0xFF0000, rgb(pixels, 4, 4));
        assertEquals(0x0000FF, rgb(pixels, 5, 4));
        assertEquals(0x448822, rgb(pixels, 59, 32));
        assertEquals(0, rgb(pixels, 59, 33));
        int[] glyph = font.glyph('A');
        for (int y = 0; y < SceneFontAtlas.GLYPH_H; y++) {
            for (int x = 0; x < SceneFontAtlas.GLYPH_W; x++) {
                int pixel = font.image().pixel(glyph[0] + x, glyph[1] + y);
                if ((pixel >>> 24) == 255) assertEquals(pixel & 0xFFFFFF, rgb(pixels, 10 + x, 15 + y));
            }
        }
    }

    @Test void textureSwitchesDoNotRepeatScissorsAndClipChangesDoNotReorderDraws() {
        var canvas = new RecordingCanvas(W, H, null);
        var streaming = SceneImage.streaming(1, 1);
        streaming.update(new int[] {0xFF00FF00});
        canvas.clip(1, 1, 30, 10);
        canvas.fill(0, 0, W, H, 0xFFFF0000);
        canvas.draw(streaming, 3, 2, PLAIN.withScale(8));
        canvas.fill(4, 2, 8, 1, 0xFF0000FF);
        canvas.clip(5, 2, 2, 1);
        canvas.fill(0, 0, W, H, -1);
        canvas.unclip();
        canvas.fill(0, 0, 1, 1, 0xFF112233);
        ByteBuffer pixels = render(canvas);
        verify(calls, times(5)).glDrawArrays(GL_TRIANGLES, 0, 6);
        verify(calls, times(2)).glScissor(anyInt(), anyInt(), anyInt(), anyInt());
        verify(calls).glEnable(GL_SCISSOR_TEST);
        verify(calls).glDisable(GL_SCISSOR_TEST);
        assertEquals(0xFF0000, rgb(pixels, 2, 2));
        assertEquals(0x00FF00, rgb(pixels, 3, 2));
        assertEquals(0x0000FF, rgb(pixels, 4, 2));
        assertEquals(0xFFFFFF, rgb(pixels, 5, 2));
        assertEquals(0x112233, rgb(pixels, 0, 0));
        assertFalse(glIsEnabled(GL_SCISSOR_TEST));
    }

    @Test void paddedAtlasMatchesStandaloneForFlipsScalingSubregionsAndTransparency() {
        int[] colors = {0xFF123456, 0xFFAB34DE, 0x80554499, 0x00FFFFFF, 0x01FFFFFF, 0xFF1344EA};
        SceneImage packed = new SceneImage(3, 2, colors);
        SceneImage dedicated = SceneImage.streaming(3, 2);
        dedicated.update(colors);
        var neighbour = new SceneImage(1, 1, new int[] {0xFFFF00FF});
        ByteBuffer actual = render(picture(packed, neighbour));
        verify(calls).glGenTextures();
        assertEquals(0x123456, rgb(actual, 0, 0));
        assertEquals(0x112233, rgb(actual, 0, 4), "zero alpha leaves the backing fill unchanged");
        assertEquals(0x112233, rgb(actual, 4, 4), "the original sub-0.004 cutoff includes alpha 1/255");
        assertEquals(0x1344EA, rgb(actual, 8, 4));
        assertEquals(0x1344EA, rgb(actual, 36, 2), "flipped right edge samples the repeated border");
        ByteBuffer reference = render(picture(dedicated, neighbour));
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int index = ((H - 1 - y) * W + x) * 4;
                assertEquals(reference.getInt(index), actual.getInt(index),
                        "atlas vs standalone at (" + x + ", " + y + ")");
            }
        }
    }

    private static RecordingCanvas picture(SceneImage image, SceneImage neighbour) {
        var canvas = new RecordingCanvas(W, H, null);
        canvas.clear(0x112233);
        canvas.draw(image, 0, 0, PLAIN.withScale(4));
        canvas.draw(neighbour, 12, 0, PLAIN.withScale(8));
        // Keep internal boundaries off pixel centres: nearest ties between two different
        // texels can round either way with width 3 vs 1024. Hit the outer edge exactly
        // with a separate flipped, one-texel region where both must clamp to the same colour.
        canvas.draw(image, 20.25f, 0.25f, PLAIN.withScale(4).withFlipX(true).withFlipY(true));
        canvas.drawRegion(image, 2, 1, 1, 1, 36.5f, 0, 8, 8, PLAIN.withFlipX(true));
        canvas.drawRegion(image, 1, 0, 2, 2, 0, 12, 18, 12, PLAIN.withFlipX(true));
        canvas.drawRegion(image, 0, 1, 3, 1, 21, 12, 36, 16, PLAIN.withFlash(0x80AA1100));
        return canvas;
    }

    @Test void sourcesOutsideAnImageUseClampToEdgeEvenAfterAnInBoundsDraw() {
        var canvas = new RecordingCanvas(W, H, null);
        var image = new SceneImage(2, 1, new int[] {0xFF12AB34, 0xFF5678EF});
        canvas.draw(image, 0, 0);
        canvas.drawRegion(image, -2, 0, 5, 1, 0, 2, 20, 4, PLAIN);
        canvas.draw(new SceneImage(2, 1, new int[] {-1, -1}), 0, 7);
        ByteBuffer pixels = render(canvas);
        assertEquals(0x12AB34, rgb(pixels, 0, 0));
        assertEquals(0x5678EF, rgb(pixels, 1, 0));
        for (int x = 0; x < 20; x++) assertEquals(x < 12 ? 0x12AB34 : 0x5678EF, rgb(pixels, x, 2));
    }

    @Test void streamingUpdatesReuseTheTextureAndNativeBufferUntilRelease() {
        var image = SceneImage.streaming(2, 1);
        image.update(new int[] {0xFFAABBCC, 0xFF010203});
        var canvas = new RecordingCanvas(W, H, null);
        canvas.draw(image, 0, 0);
        canvas.draw(image, 0, 1);
        assertEquals(0xAABBCC, rgb(render(canvas), 0, 1));
        var data = ArgumentCaptor.forClass(ByteBuffer.class);
        verify(calls).glTexImage2D(eq(GL_TEXTURE_2D), eq(0), eq(GL_RGBA8), eq(2), eq(1),
                eq(0), eq(GL_RGBA), eq(GL_UNSIGNED_BYTE), data.capture());
        image.update(new int[] {0xFF456789, 0xFF030201});
        ByteBuffer updated = render(canvas);
        assertEquals(0x456789, rgb(updated, 0, 1));
        assertEquals(0x030201, rgb(updated, 1, 0));
        assertEquals(updated, render(canvas));
        verify(calls).glGenTextures();
        verify(calls).glTexSubImage2D(eq(GL_TEXTURE_2D), eq(0), eq(0), eq(0), eq(2), eq(1),
                eq(GL_RGBA), eq(GL_UNSIGNED_BYTE), same(data.getValue()));
        renderer.releaseTextures();
        verify(calls).glDeleteTextures(anyInt());
        assertEquals(updated, render(canvas));
        verify(calls, times(2)).glGenTextures();
    }
}
