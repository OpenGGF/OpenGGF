package com.openggf.level;

import com.openggf.Engine;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.TilePriorityFBO;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.level.render.BackgroundRendererInternalAccess;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tests.rules.RequiresGameModule;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.RgbaTextureTestReadback;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashSet;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

@RequiresGameModule(SonicGame.SONIC_3K)
class TestLevelPriorityPass {
    @Test
    void spriteStartupLeavesTheFirstRealPaletteAndWaterlineIntact() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 32, CORE_41)) {
            var graphics = new GraphicsManager();
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            var programs = new HashSet<Integer>();
            int[] viewport = {3, 5, 8, 8};
            glViewport(3, 5, 8, 8);
            glClearColor(0, 1, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            doAnswer(invocation -> {
                int program = glGetInteger(GL_CURRENT_PROGRAM);
                assertTrue(programs.add(program), "prepare each sprite program just once");
                assertSpriteWarmupState(graphics, program);
                driver.glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, 1);
                return null;
            }).when(calls).glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, 1);
            doAnswer(invocation -> {
                int program = glGetInteger(GL_CURRENT_PROGRAM);
                assertEquals(graphics.getWaterShaderProgram().getProgramId(), program);
                assertTrue(programs.add(program), "prepare the immediate water draw just once");
                assertSpriteWarmupState(graphics, program);
                driver.glDrawArrays(GL_TRIANGLE_FAN, 0, 4);
                return null;
            }).when(calls).glDrawArrays(GL_TRIANGLE_FAN, 0, 4);
            try {
                GL.install(calls);
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                GL.install(driver);
                assertEquals(driver.isEmbedded() ? 3 : 0, programs.size());
                assertNotSame(graphics.getWaterShaderProgram(), graphics.getShaderProgram());
                verify(calls, never()).glFinish();
                assertTarget(0, 0, viewport);
                assertFalse(glIsEnabled(GL_STENCIL_TEST));
                assertNull(graphics.getCombinedPaletteTextureId());
                assertFalse(graphics.getTilePriorityFBO().isInitialized());
                var pixel = ByteBuffer.allocateDirect(4);
                glReadPixels(3, 5, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
                assertEquals(0x00FF00FF, pixel.getInt(0), "the window stayed green");

                var pattern = new Pattern();
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) pattern.setPixel(x, y, (byte) 1);
                }
                var dry = new Palette();
                var wet = new Palette();
                dry.setColor(1, new Palette.Color((byte) 255, (byte) 0, (byte) 0));
                wet.setColor(1, new Palette.Color((byte) 0, (byte) 0, (byte) 255));
                graphics.cachePatternTexture(pattern, 0);
                graphics.cachePaletteTexture(dry, 0);
                graphics.cacheUnderwaterPaletteTexture(new Palette[]{wet}, null);
                var mask = graphics.getTilePriorityFBO(8, 8);
                mask.begin();
                mask.end();
                graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 8, 0, 8));
                graphics.setViewport(3, 5, 8, 8);
                graphics.setScreenHeight(8);
                graphics.setWindowHeight(8);
                graphics.setUseSpritePriorityShader(true);
                assertSpriteColours(graphics, true, 4, 4);
                assertSpriteColours(graphics, true, -1, 8);
                assertSpriteColours(graphics, false, -1, 0);
                graphics.setUseSpritePriorityShader(false);
                assertSpriteColours(graphics, false, -1, 0);
                // Surface tiles use the immediate shader. Centre the waterline
                // in the letterboxed window, with four real rows on each side.
                graphics.setUseWaterShader(true);
                graphics.setBatchingEnabled(false);
                var waterShader = graphics.getWaterShaderProgram();
                waterShader.use();
                waterShader.setIndexedTextureWidth(graphics.getPatternAtlasWidth());
                waterShader.setScreenDimensions(8, 8);
                waterShader.setWindowHeight(viewport[3] + 2 * viewport[1]);
                waterShader.setWaterlineScreenY(4);
                waterShader.stop();
                assertSpriteColours(graphics, true, 4, 4);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
            }
        }
    }

    // Inspect the real context while the batch is bound. A different stencil
    // operation or sampler can make the first visible sprite repeat the setup.
    private static void assertSpriteWarmupState(GraphicsManager graphics, int program) {
        assertNotEquals(0, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
        if (program == graphics.getInstancedShaderProgram().getProgramId()
                || program == graphics.getWaterShaderProgram().getProgramId()) {
            assertFalse(glIsEnabled(GL_STENCIL_TEST));
        } else {
            assertTrue(glIsEnabled(GL_STENCIL_TEST));
            assertEquals(GL_EQUAL, glGetInteger(GL_STENCIL_FUNC));
            assertEquals(GL_INCR, glGetInteger(GL_STENCIL_PASS_DEPTH_PASS));
            int ownership = glGetUniformLocation(program, "NativeSpriteOwnership");
            assertNotEquals(-1, ownership);
            assertEquals(1, glGetUniformi(program, ownership));
        }
        assertTrue(glIsEnabled(GL_BLEND));
        int active = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        assertNotEquals(0, glGetInteger(GL_TEXTURE_BINDING_2D));
        assertEquals(GL_NEAREST, glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER));
        assertEquals(GL_NEAREST, glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER));
        assertEquals(GL_CLAMP_TO_EDGE, glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S));
        assertEquals(GL_CLAMP_TO_EDGE, glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T));
        glActiveTexture(active);
    }

    private static void assertSpriteColours(GraphicsManager graphics, boolean water, int line, int wetRows) {
        glClear(GL_COLOR_BUFFER_BIT);
        graphics.setWaterEnabled(water);
        graphics.setWaterlineScreenY(line);
        graphics.beginPatternBatch();
        graphics.renderPatternWithId(0, new PatternDesc(), 0, graphics.getConfiguredScreenHeightPx() - 8);
        graphics.flushPatternBatch();
        graphics.flushWithCamera((short) 0, (short) 0, (short) 8, (short) 8);
        var column = ByteBuffer.allocateDirect(8 * 4);
        glReadPixels(5, 5, 1, 8, GL_RGBA, GL_UNSIGNED_BYTE, column);
        for (int row = 0; row < 8; row++) {
            assertEquals(row < wetRows ? 255 : 0, column.get(row * 4 + 2) & 255, "blue at row " + row);
            assertEquals(row < wetRows ? 0 : 255, column.get(row * 4) & 255, "red at row " + row);
        }
    }

    @Test
    void warmedMaskBorrowsHostViewportAndRestoresPrivateTargets() throws Exception {
        var level = GameServices.level();
        var graphics = GameServices.graphics();
        var renderer = level.spritePresentationRenderer();
        short width = (short) level.cachedScreenWidth;
        short height = (short) level.cachedScreenHeight;
        try (var context = PresentationOffscreenTestContext.openConfigured(width, height, CORE_41)) {
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            graphics.setHeadlessMode(false);
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                var pattern = new Pattern();
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 4; x++) pattern.setPixel(x, y, (byte) 1);
                }
                graphics.cachePatternTexture(pattern, 0);
                graphics.cachePaletteTexture(new Palette(), 0);
                var tile = graphics.getPatternAtlas().getEntry(0);
                var tilemap = graphics.getTilemapGpuRenderer();
                tilemap.setPatternLookupData(new byte[] {
                        (byte) tile.tileX(), (byte) tile.tileY(), (byte) tile.atlasIndex(), -1}, 1);
                // Same tile twice on palette line 2. Only the first has its priority bit set.
                tilemap.setTilemapData(TilemapGpuRenderer.Layer.FOREGROUND,
                        new byte[] {0, (byte) 0x90, 0, -1, 0, 0x10, 0, -1}, 2, 1);
                var background = graphics.getBackgroundRenderer();
                SpriteSatInternalAccess.allowDefaultStencilReuse(graphics);
                GL.install(calls);
                assertTrue(graphics.getTilePriorityFBO(width, height).isInitialized());
                verify(calls, times(driver.isEmbedded() ? 0 : 1)).glFinish();

                int[] viewport = {3, 5, width - 6, height - 10};
                glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                clearInvocations(calls);
                GraphicsSceneInternalAccess.noteLevelViewport(graphics, viewport, false);
                renderer.renderHighPriorityTilesToFBO(false);
                GraphicsSceneInternalAccess.flushHostSceneWithCamera(graphics, (short) 0, (short) 0, width, height);
                verify(calls).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));
                // Only host admission reads the framebuffer bindings.
                verify(calls).glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
                verify(calls).glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
                verify(calls, never()).glGetIntegerv(eq(GL_VIEWPORT), any(int[].class));
                assertTarget(0, 0, viewport);
                assertMask(graphics.getTilePriorityFBO(), true);

                int draw = glGenFramebuffers();
                int read = glGenFramebuffers();
                try {
                    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
                    glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
                    renderer.renderHighPriorityTilesToFBO(true);
                    graphics.flushWithCamera((short) 0, (short) 0, width, height);
                    assertMask(graphics.getTilePriorityFBO(), false);
                    assertTarget(draw, read, viewport);
                    renderer.renderHighPriorityTilesToFBO(false);
                    graphics.flushWithCamera((short) 0, (short) 0, width, height);
                    assertMask(graphics.getTilePriorityFBO(), true);
                    assertTarget(draw, read, viewport);
                } finally {
                    glBindFramebuffer(GL_FRAMEBUFFER, 0);
                    glDeleteFramebuffers(draw);
                    glDeleteFramebuffers(read);
                }

                int[] lines = new int[height];
                background.uploadHScroll(lines);
                int[] biased = lines.clone();
                biased[0] = 128;
                int overlay = BackgroundRendererInternalAccess.uploadOverlayHScroll(background, biased);
                assertNotEquals(0, overlay);
                assertNotEquals(background.getHScrollTextureId(), overlay);
                clearInvocations(calls);
                background.uploadHScroll(lines);
                verify(calls, never()).glBindTexture(GL_TEXTURE_2D, background.getHScrollTextureId());
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                GL.install(driver);
                graphics.cleanup();
                graphics.initHeadless();
            }
        }
    }

    private static void assertMask(TilePriorityFBO fbo, boolean visible) {
        byte[] row = RgbaTextureTestReadback.read(fbo.getTextureId(), 0, fbo.getHeight() - 3, 16, 1);
        for (int x = 0; x < 16; x++) {
            boolean occludes = visible && x < 4;
            assertEquals(occludes ? 255 : 0, row[x * 4] & 255, "Occlusion at x=" + x);
            assertEquals(occludes ? 170 : 0, row[x * 4 + 1] & 255, "Palette priority at x=" + x);
        }
    }

    private static void assertTarget(int draw, int read, int[] viewport) {
        assertEquals(draw, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
        assertEquals(read, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
        int[] actual = new int[4];
        glGetIntegerv(GL_VIEWPORT, actual);
        assertArrayEquals(viewport, actual);
    }
}
