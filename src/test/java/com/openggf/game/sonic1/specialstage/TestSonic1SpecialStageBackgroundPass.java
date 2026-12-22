package com.openggf.game.sonic1.specialstage;

import com.openggf.game.SpecialStageViewport;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsProjectionAccess;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.util.FboHelper;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

class TestSonic1SpecialStageBackgroundPass {
    @Test
    void bothLayersShareReadbacksButRestoreTheActualTargetAndLeaveTheSidebarsAlone() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(416, 240,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            var bg = new Sonic1SpecialStageBackgroundRenderer(graphics);
            var fg = new Sonic1SpecialStageBackgroundRenderer(graphics);
            var pass = new Sonic1SpecialStageBackgroundRenderer.BackgroundPass(bg, fg);
            var host = FboHelper.createColorOnly(416, 240, GL_CLAMP_TO_EDGE);
            var driver = GL.driver();
            int callerTexture = glGenTextures();
            int callerVao = glGenVertexArrays();
            try {
                bg.init();
                fg.init();
                bg.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(400));
                fg.setSpecialStageViewport(SpecialStageViewport.fromLogicalWidth(400));
                bg.setFillTransparentWithBackdrop(true);
                bg.setBackdropColor(1, 0, 0);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, host.fboId());
                glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
                glViewport(8, 8, 400, 224);
                glClearColor(0, 0, 1, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                glEnable(GL_SCISSOR_TEST);
                glScissor(48, 8, 320, 224);
                glEnable(GL_BLEND);
                glBlendEquationSeparate(GL_FUNC_REVERSE_SUBTRACT, GL_FUNC_ADD);
                glBlendFuncSeparate(GL_ZERO, GL_ONE, GL_ONE, GL_ZERO);
                glBindVertexArray(callerVao);
                for (int unit = 0; unit < 3; unit++) {
                    glActiveTexture(GL_TEXTURE0 + unit);
                    glBindTexture(GL_TEXTURE_2D, callerTexture);
                }

                var projection = OrthoMatrix.ortho2D(0, 400, 0, 224);
                graphics.setProjectionMatrixBuffer(projection);
                var calls = mock(GlDriver.class, delegatesTo(driver));
                GL.install(calls);
                pass.open(48, 8, 320, 224);
                try {
                    // Overlap two opaque stripes with transparent edges on both layers.
                    bg.beginTilePass(224);
                    stripe(64, 96, 0, 1, 0);
                    bg.endTilePass();
                    fg.beginTilePass(224);
                    stripe(128, 96, 1, 1, 0);
                    fg.endTilePass();
                    bg.renderWithShader(0);
                    fg.renderWithShader(0);
                } finally {
                    pass.close();
                    GL.install(driver);
                }
                verify(calls).glGetIntegerv(eq(GL_VIEWPORT), any(int[].class));
                verify(calls).glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
                verify(calls).glGetInteger(GL_CURRENT_PROGRAM);
                verify(calls, never()).glGetIntegerv(eq(GL_SCISSOR_BOX), any(int[].class));
                assertSame(projection, graphics.getProjectionMatrixBuffer());
                assertEquals(host.fboId(), glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
                assertEquals(0, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
                assertTrue(glIsEnabled(GL_BLEND));
                assertEquals(GL_FUNC_REVERSE_SUBTRACT, glGetInteger(GL_BLEND_EQUATION_RGB));
                assertEquals(GL_ZERO, glGetInteger(GL_BLEND_SRC_RGB));
                assertEquals(callerVao, glGetInteger(GL_VERTEX_ARRAY_BINDING));
                assertEquals(GL_TEXTURE0 + 2, glGetInteger(GL_ACTIVE_TEXTURE));
                for (int unit = 2; unit >= 0; unit--) {
                    glActiveTexture(GL_TEXTURE0 + unit);
                    assertEquals(callerTexture, glGetInteger(GL_TEXTURE_BINDING_2D));
                }
                glBindFramebuffer(GL_READ_FRAMEBUFFER, host.fboId());
                assertEquals(0x0000ffff, pixel(47));
                assertEquals(0xff0000ff, pixel(48));
                assertEquals(0x00ff00ff, pixel(48 + 80), "rear through transparent foreground");
                assertEquals(0xffff00ff, pixel(48 + 144), "foreground wins the overlap");
                assertEquals(0xffff00ff, pixel(48 + 192), "foreground above the backdrop");
                assertEquals(0xff0000ff, pixel(367));
                assertEquals(0x0000ffff, pixel(368));

                // An independent call after this frame must observe its own viewport and scissor.
                glDisable(GL_SCISSOR_TEST);
                glScissor(1, 2, 3, 4);
                glViewport(0, 0, 320, 224);
                graphics.setProjectionMatrixBuffer(null);
                bg.beginFBOProjection();
                bg.endFBOProjection();
                assertNull(GraphicsProjectionAccess.matrixOverride(graphics));
                bg.setSpecialStageViewport(SpecialStageViewport.nativeViewport());
                bg.renderWithShader(1);
                assertFalse(glIsEnabled(GL_SCISSOR_TEST));
                int[] scissor = new int[4];
                glGetIntegerv(GL_SCISSOR_BOX, scissor);
                assertArrayEquals(new int[] {1, 2, 3, 4}, scissor);
                assertEquals(0xff0000ff, pixel(0));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                bg.cleanup();
                fg.cleanup();
                glDeleteTextures(callerTexture);
                glDeleteVertexArrays(callerVao);
                FboHelper.destroy(host);
            }
        }
    }

    private static void stripe(int x, int width, float r, float g, float b) {
        glEnable(GL_SCISSOR_TEST);
        glScissor(x, 0, width, 512);
        glClearColor(r, g, b, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        glDisable(GL_SCISSOR_TEST);
    }

    private static int pixel(int x) {
        ByteBuffer rgba = ByteBuffer.allocateDirect(4);
        glReadPixels(x, 112, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
        return rgba.getInt(0);
    }
}
