package com.openggf;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.TexturedQuadRenderer;

import java.io.IOException;

import static com.openggf.platform.gl.GL.*;

/**
 * Render-thread owner of the media check screen's GL resources. It draws into the window's default
 * framebuffer between the engine's own frames, so it saves every piece of GL state it touches and
 * puts it back before returning.
 */
final class MediaCheckRenderer implements AutoCloseable {
    /**
     * The window's framebuffer (0 for the window itself) and the game picture's place in it, as the
     * engine laid them out.
     */
    record Frame(int framebuffer, int windowWidth, int windowHeight, int x, int y, int width, int height,
                 int pictureWidth, int pictureHeight) { }

    private MenuPixelFont font;
    private TexturedQuadRenderer renderer;

    void paint(Frame frame, String name, double fraction) {
        if (frame.windowWidth() <= 0 || frame.windowHeight() <= 0 || frame.width() <= 0 || frame.height() <= 0) return;
        ensureResources();
        int[] framebuffer = new int[1], viewport = new int[4], scissorBox = new int[4];
        int[] program = new int[1], vertexArray = new int[1], arrayBuffer = new int[1];
        int[] activeTexture = new int[1], texture = new int[1];
        int[] blendSrcRgb = new int[1], blendDstRgb = new int[1], blendSrcAlpha = new int[1], blendDstAlpha = new int[1];
        float[] clearColor = new float[4];
        glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, framebuffer);
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_SCISSOR_BOX, scissorBox);
        glGetIntegerv(GL_CURRENT_PROGRAM, program);
        glGetIntegerv(GL_VERTEX_ARRAY_BINDING, vertexArray);
        glGetIntegerv(GL_ARRAY_BUFFER_BINDING, arrayBuffer);
        glGetIntegerv(GL_ACTIVE_TEXTURE, activeTexture);
        glActiveTexture(GL_TEXTURE0);
        glGetIntegerv(GL_TEXTURE_BINDING_2D, texture);
        glGetIntegerv(GL_BLEND_SRC_RGB, blendSrcRgb);
        glGetIntegerv(GL_BLEND_DST_RGB, blendDstRgb);
        glGetIntegerv(GL_BLEND_SRC_ALPHA, blendSrcAlpha);
        glGetIntegerv(GL_BLEND_DST_ALPHA, blendDstAlpha);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, clearColor);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST), blend = glIsEnabled(GL_BLEND);
        boolean depth = glIsEnabled(GL_DEPTH_TEST), stencil = glIsEnabled(GL_STENCIL_TEST);
        try {
            glBindFramebuffer(GL_FRAMEBUFFER, frame.framebuffer());
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_DEPTH_TEST);
            glDisable(GL_STENCIL_TEST);
            glViewport(0, 0, frame.windowWidth(), frame.windowHeight());
            float[] matte = MenuChrome.INK;
            glClearColor(matte[0], matte[1], matte[2], 1f);
            glClear(GL_COLOR_BUFFER_BIT);
            glViewport(frame.x(), frame.y(), frame.width(), frame.height());
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            renderer.setProjectionMatrix(OrthoMatrix.ortho2D(0, frame.pictureWidth(), 0, frame.pictureHeight()));
            font.beginMegaBatch();
            MediaCheckPresentation.render(font, name, fraction, frame.pictureWidth());
            font.endMegaBatch();
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, framebuffer[0]);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            glScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            toggle(GL_SCISSOR_TEST, scissor);
            toggle(GL_BLEND, blend);
            toggle(GL_DEPTH_TEST, depth);
            toggle(GL_STENCIL_TEST, stencil);
            glBlendFuncSeparate(blendSrcRgb[0], blendDstRgb[0], blendSrcAlpha[0], blendDstAlpha[0]);
            glClearColor(clearColor[0], clearColor[1], clearColor[2], clearColor[3]);
            glUseProgram(program[0]);
            glBindVertexArray(vertexArray[0]);
            glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer[0]);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture[0]);
            glActiveTexture(activeTexture[0]);
        }
    }

    private static void toggle(int capability, boolean enabled) {
        if (enabled) glEnable(capability);
        else glDisable(capability);
    }

    private void ensureResources() {
        if (renderer != null) return;
        var created = new TexturedQuadRenderer();
        var createdFont = new MenuPixelFont();
        try {
            created.init();
            createdFont.init("pixel-font.png", created);
            renderer = created;
            font = createdFont;
        } catch (IOException | RuntimeException failure) {
            createdFont.cleanup();
            created.cleanup();
            throw new IllegalStateException("Unable to render the media check screen", failure);
        }
    }

    @Override
    public void close() {
        if (font != null) { font.cleanup(); font = null; }
        if (renderer != null) { renderer.cleanup(); renderer = null; }
    }
}
