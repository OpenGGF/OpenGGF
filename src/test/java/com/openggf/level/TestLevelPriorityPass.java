package com.openggf.level;

import com.openggf.Engine;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsSceneInternalAccess;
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

import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

@RequiresGameModule(SonicGame.SONIC_3K)
class TestLevelPriorityPass {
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
