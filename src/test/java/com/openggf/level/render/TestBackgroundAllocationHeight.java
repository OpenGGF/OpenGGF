package com.openggf.level.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.opengl.GL11.*;

/** The background target only grows, so a level can follow a scene that needed a taller one. */
class TestBackgroundAllocationHeight {
    private static final int RASTER_HEIGHT = 256;

    @Test
    void backgroundRowsDoNotMoveAfterATallerScene() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224, ENGINE_CORE)) {
            GraphicsManager graphics = new GraphicsManager();
            graphics.setViewport(0, 0, 320, 224);
            BackgroundRenderer renderer = new BackgroundRenderer(graphics);
            try {
                renderer.init("shaders/shader_parallax_bg.glsl");
                assertRows(renderer, 0);
                assertRows(renderer, 9);
                // Sonic 2's two-player demo rasters both halves of its double-height picture.
                renderer.ensureCapacity(320, 464);
                assertRows(renderer, 0);
                assertRows(renderer, 9);
            } finally {
                renderer.cleanup();
            }
        }
    }

    private static void assertRows(BackgroundRenderer renderer, int vScroll) {
        glViewport(0, 0, 320, 224);
        renderer.beginTilePass(320, RASTER_HEIGHT, true);
        glEnable(GL_SCISSOR_TEST);
        for (int row = 0; row < RASTER_HEIGHT; row++) {
            glScissor(0, RASTER_HEIGHT - 1 - row, 320, 1);
            glClearColor(row / 255f, 0, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
        }
        glDisable(GL_SCISSOR_TEST);
        renderer.endTilePass();
        renderer.renderWithScrollWide(new int[224], 0, 0, vScroll);

        var pixel = MemoryUtil.memAlloc(4);
        try {
            for (int line = 0; line < 224; line++) {
                glReadPixels(8, 223 - line, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(line + vScroll, pixel.get(0) & 255, "background row shown on line " + line);
            }
        } finally {
            MemoryUtil.memFree(pixel);
        }
        assertEquals(GL_NO_ERROR, glGetError());
    }
}
