package com.openggf.graphics;

import com.openggf.Engine;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * Mesa accepts vertex attribute calls without a vertex array. OpenGL 4.2 and later do not, and the
 * error stopped the game at the next title card (#1819).
 */
class TestPatternDrawHandover {
    @Test
    void aRectangleAfterATileLeavesNoAttributeCallWithoutAVertexArray() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 16, ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                graphics.cachePatternTexture(new Pattern(), 0);
                graphics.cachePaletteTexture(new Palette(), 0);
                graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 32, 0, 16));
                graphics.setBatchingEnabled(false);
                doAnswer(call -> {
                    assertNotEquals(0, driver.glGetInteger(GL_VERTEX_ARRAY_BINDING), "attribute switched off with no array");
                    driver.glDisableVertexAttribArray(call.getArgument(0));
                    return null;
                }).when(calls).glDisableVertexAttribArray(anyInt());
                GL.install(calls);

                Runnable tile = () -> graphics.renderPatternWithId(0, new PatternDesc(0), 0, 0);
                Runnable rectangle = () -> graphics.registerCommand(
                        GLCommand.screenSpaceRect(graphics, 16, 0, 0, 8, 8, -1));
                tile.run();
                rectangle.run();
                graphics.flushWithCamera((short) 0, (short) 0, (short) 32, (short) 16);
                // A renderer that puts the array away without telling the tile renderer is just as harmless.
                tile.run();
                graphics.registerCommand((x, y, w, h) -> glBindVertexArray(0));
                graphics.flushWithCamera((short) 0, (short) 0, (short) 32, (short) 16);

                // Two for the rectangle, three when the second tile is tidied away.
                verify(calls, times(5)).glDisableVertexAttribArray(anyInt());
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
            }
        }
    }
}
