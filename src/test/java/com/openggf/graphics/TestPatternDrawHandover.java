package com.openggf.graphics;

import com.openggf.Engine;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * Rectangles and full-screen passes put away the vertex array that tiles draw from. Tiles drawn after one went
 * missing, and tidying up made calls that Mesa accepts but OpenGL 4.2 and later do not. That error stopped the
 * game at the next title card (#1819).
 */
class TestPatternDrawHandover {
    @Test
    void tilesStillDrawAfterAnotherRendererWithoutAnInvalidCall() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 16, ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            var quad = new QuadRenderer();
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                var art = new Pattern();
                for (int i = 0; i < 64; i++) art.setPixel(i % 8, i / 8, (byte) 1);
                graphics.cachePatternTexture(art, 0);
                var palette = new Palette();
                palette.setColor(1, new Palette.Color((byte) 64, (byte) 0, (byte) 0));
                graphics.cachePaletteTexture(palette, 0);
                graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 32, 208, 224));
                graphics.setBatchingEnabled(false);
                glViewport(0, 0, 32, 16);
                doAnswer(call -> {
                    assertNotEquals(0, driver.glGetInteger(GL_VERTEX_ARRAY_BINDING), "attribute switched off with no array");
                    driver.glDisableVertexAttribArray(call.getArgument(0));
                    return null;
                }).when(calls).glDisableVertexAttribArray(anyInt());
                GL.install(calls);

                GLCommandable rectangle = GLCommand.screenSpaceRect(graphics, 224, 8, 0, 16, 8, -1);
                GLCommandable screen = (x, y, w, h) -> quad.draw(0, 0, 1, 1);
                GLCommandable stranger = (x, y, w, h) -> glBindVertexArray(0);
                for (var other : new GLCommandable[]{rectangle, screen, stranger}) {
                    glClearColor(0, 0, 0, 1);
                    glClear(GL_COLOR_BUFFER_BIT);
                    graphics.renderPatternWithId(0, new PatternDesc(0), 0, 0);
                    graphics.registerCommand(other);
                    if (other != stranger) graphics.renderPatternWithId(0, new PatternDesc(0), 24, 0);
                    graphics.flushWithCamera((short) 0, (short) 0, (short) 32, (short) 16);
                    assertEquals(64, red(4), "tile before");
                    if (other != stranger) assertEquals(64, red(28), "tile after");
                    assertEquals(GL_NO_ERROR, glGetError());
                }
                verify(calls, atLeastOnce()).glDisableVertexAttribArray(anyInt());
            } finally {
                GL.install(driver);
                quad.cleanup();
                graphics.cleanup();
            }
        }
    }

    private static int red(int x) {
        var pixels = ByteBuffer.allocateDirect(32 * 16 * 4);
        glReadPixels(0, 0, 32, 16, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        int most = 0;
        for (int y = 0; y < 16; y++) most = Math.max(most, pixels.get((y * 32 + x) * 4) & 255);
        return most;
    }
}
