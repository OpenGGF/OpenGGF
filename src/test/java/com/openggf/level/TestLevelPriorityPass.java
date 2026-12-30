package com.openggf.level;

import com.openggf.Engine;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

@RequiresGameModule(SonicGame.SONIC_3K)
class TestLevelPriorityPass {
    @Test
    void spriteStartupLeavesTheFirstRealPaletteAndWaterlineIntact() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(32, 32, ENGINE_CORE)) {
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
        try (var context = PresentationOffscreenTestContext.openConfigured(width, height, ENGINE_CORE)) {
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

    @Test
    void scaledColourMatchesSeparatePassesAndLeavesTheMaskReadyForSprites() throws Exception {
        var level = GameServices.level();
        var graphics = GameServices.graphics();
        int width = level.cachedScreenWidth, height = level.cachedScreenHeight;
        var previousLevel = level.level;
        var previousTiles = level.tilemapManager;
        var previousScroll = level.parallaxManager;
        var previousFeatures = level.zoneFeatureProvider;
        // Fractional scale with ties on logical row boundaries and a nonzero origin.
        int[] viewport = {7, 13, width * 2 + 24, height * 2 + 32};
        try (var context = PresentationOffscreenTestContext.openConfigured(
                viewport[2] + 16, 2080, ENGINE_CORE)) {
            var driver = GL.driver();
            graphics.setHeadlessMode(false);
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                SpriteSatInternalAccess.allowDefaultStencilReuse(graphics);
                graphics.setViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                glDisable(GL_BLEND);
                installAlternatingTerrain(level, width, height);
                byte[] expected = terrainPixels(level, viewport, false);
                byte[] expectedMask = RgbaTextureTestReadback.read(graphics.getTilePriorityFBO().getTextureId(), 0, 0, width, height);
                assertNotEquals(expectedMask[0], expectedMask[8 * 4], "Both priorities must be visible");
                if (driver.isEmbedded()) {
                    // An uncleared terrain target must replace stale priority even over empty tiles.
                    var terrain = com.openggf.level.render.BackgroundRendererInternalAccess.terrainWithPriority(
                            graphics.getBackgroundRenderer(), width, height);
                    terrain.begin();
                    try {
                        glClearColor(1, 1, 1, 1);
                        glClear(GL_COLOR_BUFFER_BIT);
                    } finally {
                        terrain.end();
                    }
                } else {
                    checkDesktopForeground(level, viewport, driver, expected);
                }
                var calls = mock(GlDriver.class, delegatesTo(driver));
                GL.install(calls);
                assertArrayEquals(expected, terrainPixels(level, viewport, true));
                verify(calls).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));
                assertTarget(0, 0, viewport);
                assertArrayEquals(expectedMask, RgbaTextureTestReadback.read(
                        graphics.getTilePriorityFBO().getTextureId(), 0, 0, width, height));

                if (driver.isEmbedded()) {
                    // Sonic 2's two-player demo leaves a double-height target behind.
                    // The next level must go back to the single terrain pass.
                    var background = graphics.getBackgroundRenderer();
                    background.uploadHScroll(new int[448]);
                    com.openggf.level.render.BackgroundRendererWidth.apply(background, width);
                    background.uploadHScroll(new int[224]);
                    clearInvocations(calls);
                    assertArrayEquals(expected, terrainPixels(level, viewport, true));
                    verify(calls).glBlendEquationSeparate(GL_FUNC_ADD, GL_MAX);
                }

                // Android enters the stock terrain commands with alpha blending enabled.
                // Recheck the fast path here so falling back on every phone cannot pass.
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                byte[] blended = terrainPixels(level, viewport, false);
                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                clearInvocations(calls);
                assertArrayEquals(blended, terrainPixels(level, viewport, true));
                verify(calls).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));

                glEnable(GL_BLEND);
                glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
                clearInvocations(calls);
                assertArrayEquals(blended, terrainPixels(level, viewport, GameMode.BONUS_STAGE));
                verify(calls, times(driver.isEmbedded() ? 1 : 0)).glBlendEquationSeparate(GL_FUNC_ADD, GL_MAX);
                assertTarget(0, 0, viewport);

                // Keep the original mask semantics on overlapping high tiles. The
                // rear plane can hide sprites even behind a low foreground pixel.
                verifyOverlappingPlanes(level, viewport, calls, driver.isEmbedded());
                installAlternatingTerrain(level, width, height);

                // Shimmer can move visible tiles independently of the sprite
                // mask. Use the original mask draw whenever it is active.
                var tiles = graphics.getTilemapGpuRenderer();
                tiles.setShimmerState(0, 1);
                clearInvocations(calls);
                assertArrayEquals(expected, terrainPixels(level, viewport, true));
                verify(calls, never()).glBlendEquationSeparate(GL_FUNC_ADD, GL_MAX);
                assertArrayEquals(expectedMask, RgbaTextureTestReadback.read(
                        graphics.getTilePriorityFBO().getTextureId(), 0, 0, width, height));
                tiles.setShimmerState(0, 0);

                // Window replacement clips in physical pixels. A fractional scale can
                // put the scissor edge between two copies of the same logical row.
                level.zoneFeatureProvider = mock(com.openggf.game.ZoneFeatureProvider.class);
                when(level.zoneFeatureProvider.foregroundWindow()).thenReturn(
                        new com.openggf.graphics.ForegroundWindow(width / 8, height / 8, 5, new int[width / 8 * (height / 8)]));
                clearInvocations(calls);
                byte[] windowed = terrainPixels(level, viewport, true);
                verify(calls).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));
                assertArrayEquals(windowed, terrainPixels(level, viewport, false));

                // A high-priority background tile with a horizontal flip paints
                // the opposite edge. It must cover low foreground and stay below high.
                var tilemap = graphics.getTilemapGpuRenderer();
                tilemap.setTilemapData(TilemapGpuRenderer.Layer.BACKGROUND,
                        new byte[] {0, (byte) 0xa0, 0, -1}, 1, 1);
                level.zoneFeatureProvider = mock(com.openggf.game.ZoneFeatureProvider.class);
                byte[] noReplay = terrainPixels(level, viewport, false);
                var effect = new com.openggf.game.sonic3k.render.HczBgHighPriorityForegroundOverlayEffect();
                var effectContext = new com.openggf.game.render.SpecialRenderEffectContext(
                        GameServices.camera(), 0, level, graphics);
                doAnswer(invocation -> {
                    effect.render(effectContext);
                    return null;
                }).when(level.zoneFeatureProvider).renderAfterForeground(any());
                byte[] replay = terrainPixels(level, viewport, false);
                assertFalse(java.util.Arrays.equals(noReplay, replay), "The replay must change visible pixels");
                byte[] replayMask = RgbaTextureTestReadback.read(
                        graphics.getTilePriorityFBO().getTextureId(), 0, 0, width, height);
                clearInvocations(calls);
                assertArrayEquals(replay, terrainPixels(level, viewport, true));
                verify(calls, never()).glBlendEquationSeparate(GL_FUNC_ADD, GL_MAX);
                verify(calls, times(driver.isEmbedded() ? 2 : 1)).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));
                assertArrayEquals(replayMask, RgbaTextureTestReadback.read(
                        graphics.getTilePriorityFBO().getTextureId(), 0, 0, width, height));
                assertArrayEquals(replay, terrainPixels(level, viewport, false), "Reuse a consumed overlay normally");

                // A queued draw between priorities must still appear below the high tiles.
                clearInvocations(calls);
                level.zoneFeatureProvider = mock(com.openggf.game.ZoneFeatureProvider.class);
                doAnswer(invocation -> {
                    graphics.registerCommand((x, y, w, h) -> {
                        glClearColor(1, 1, 1, 1);
                        glClear(GL_COLOR_BUFFER_BIT);
                    });
                    return null;
                }).when(level.zoneFeatureProvider).renderAfterForeground(any());
                byte[] overlay = terrainPixels(level, viewport, true);
                verify(calls).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));
                assertArrayEquals(overlay, terrainPixels(level, viewport, false));
                assertFalse(java.util.Arrays.equals(expected, overlay));
                assertEquals(GL_NO_ERROR, glGetError());

                if (driver.isEmbedded()) {
                    GL.install(driver);
                    var terrain = BackgroundRendererInternalAccess.terrainWithPriority(
                            graphics.getBackgroundRenderer(), width, height);
                    assertNotNull(terrain);
                    checkTerrainRows(terrain);
                } else {
                    // A replacement shader need not support the stock -1 selector.
                    GL.install(driver);
                    level.zoneFeatureProvider = null;
                    tilemap.cleanup();
                    tilemap.init("shaders/test_separate_priorities.frag");
                    installAlternatingTerrain(level, width, height);
                    byte[] custom = terrainPixels(level, viewport, false);
                    assertEquals(255, custom[1] & 255, "High priority paints odd columns green");
                    assertEquals(255, custom[4] & 255, "Low priority paints even columns red");
                    assertArrayEquals(custom, terrainPixels(level, viewport, true));
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                level.level = previousLevel;
                level.tilemapManager = previousTiles;
                level.parallaxManager = previousScroll;
                level.zoneFeatureProvider = previousFeatures;
                GL.install(driver);
                graphics.cleanup();
                graphics.initHeadless();
            }
        }
    }

    private static void checkDesktopForeground(LevelManager level, int[] viewport, GlDriver driver, byte[] expected) {
        var calls = mock(GlDriver.class, delegatesTo(driver));
        var order = new ArrayList<String>();
        doAnswer(invocation -> {
            int program = driver.glGetInteger(GL_CURRENT_PROGRAM);
            int priority = driver.glGetUniformLocation(program, "PriorityPass");
            if (priority >= 0) {
                if (driver.glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == 0) {
                    order.add("colour " + driver.glGetUniformi(program, priority));
                } else if (driver.glGetUniformi(program, driver.glGetUniformLocation(program, "MaskOutput")) != 0) {
                    order.add("mask");
                }
            }
            driver.glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
            return null;
        }).when(calls).glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        var effects = GameServices.specialRenderEffectRegistry();
        var saved = effects.capture();
        try {
            GL.install(calls);
            assertArrayEquals(expected, terrainPixels(level, viewport, true));
            assertEquals(List.of("mask", "colour -1"), order);

            order.clear();
            effects.register(new SpecialRenderEffect() {
                @Override public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.SPRITE_PRIORITY_MASK; }
                @Override public void render(SpecialRenderEffectContext context) { order.add("effect"); }
            });
            assertArrayEquals(expected, terrainPixels(level, viewport, true));
            assertEquals(List.of("colour 0", "mask", "effect", "colour 1"), order);
            effects.restore(saved);

            // Fail between the consumed low draw and its queued replacement.
            // The next caller-owned frame must recover both separate commands.
            var failure = new IllegalStateException("mask clear failed");
            doThrow(failure).when(calls).glClearBufferfv(eq(GL_COLOR), eq(0), any(FloatBuffer.class));
            assertSame(failure, assertThrows(IllegalStateException.class, () -> terrainPixels(level, viewport, true)));
            assertTarget(0, 0, viewport);
            order.clear();
            assertArrayEquals(expected, terrainPixels(level, viewport, false));
            assertEquals(List.of("colour 0", "mask", "colour 1"), order);
        } finally {
            effects.restore(saved);
            GL.install(driver);
        }
    }

    // A narrow strip exercises every output row without reading a second full
    // window. Alternate fast and fallback sizes on the same renderer.
    private static void checkTerrainRows(TilePriorityFBO target) {
        var background = GameServices.graphics().getBackgroundRenderer();
        var data = ByteBuffer.allocateDirect(2049 * 4);
        glDisable(GL_BLEND);
        glDisable(GL_SCISSOR_TEST);
        for (int[] size : new int[][]{{224, 1080}, {223, 1079}, {512, 2048}, {224, 2049}, {224, 565}}) {
            int height = size[0], rows = size[1];
            target.resize(1, height);
            data.clear();
            for (int y = 0; y < height; y++) {
                data.put((byte) y).put((byte) (y >> 8)).put((byte) 0).put((byte) 64);
            }
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, target.getTextureId());
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 1, height, GL_RGBA, GL_UNSIGNED_BYTE, data.flip());
            glBindTexture(GL_TEXTURE_2D, 0);
            glViewport(7, 13, 2, rows);
            BackgroundRendererInternalAccess.presentTerrain(background, target.getTextureId(), new int[]{7, 13, 2, rows});
            glReadPixels(7, 13, 1, rows, GL_RGBA, GL_UNSIGNED_BYTE, data.clear());
            for (int y = 0; y < rows; y++) {
                int source = (data.get(4 * y) & 255) + ((data.get(4 * y + 1) & 255) << 8);
                int fromTop = (2 * (rows - y) - 1) * height / (2 * rows);
                assertEquals(height - 1 - fromTop, source, "row " + y + " at height " + rows);
                assertEquals(255, data.get(4 * y + 3) & 255);
            }
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    private static void verifyOverlappingPlanes(LevelManager level, int[] viewport, GlDriver calls, boolean embedded) {
        var graphics = GameServices.graphics();
        var tiles = graphics.getTilemapGpuRenderer();
        int width = level.cachedScreenWidth, height = level.cachedScreenHeight;
        byte[] front = new byte[width / 8 * (height / 8) * 4];
        byte[] rear = new byte[front.length];
        for (int line = 1; line < 4; line++) {
            var palette = new Palette();
            palette.getColor(1).fromSegaFormat(0x000e << (line % 3 * 4));
            palette.getColor(2).fromSegaFormat(0x0eee);
            graphics.cachePaletteTexture(palette, line);
        }
        for (int i = 0; i < front.length; i += 4) {
            int line = (i / 8) & 3;
            front[i + 1] = (byte) (((i & 4) == 0 ? 0x80 : 0) | line << 3);
            rear[i + 1] = (byte) (0xa0 | (3 - line) << 3);
            front[i + 3] = rear[i + 3] = -1;
        }
        tiles.setTilemapData(TilemapGpuRenderer.Layer.FOREGROUND, front, width / 8, height / 8);
        tiles.setTilemapData(TilemapGpuRenderer.Layer.BACKGROUND, rear, width / 8, height / 8);
        int mask = graphics.getTilePriorityFBO().getTextureId();
        byte[] expected = terrainPixels(level, viewport, false);
        byte[] priority = RgbaTextureTestReadback.read(mask, 0, 0, width, height);
        int seen = 0;
        for (int i = 0; i < priority.length; i += 4) {
            if (priority[i] != 0) seen |= 1 << ((priority[i + 1] & 255) / 85);
        }
        assertEquals(15, seen, "Exercise all four high-priority palette lines");
        clearInvocations(calls);
        assertArrayEquals(expected, terrainPixels(level, viewport, true));
        verify(calls, times(embedded ? 1 : 0)).glBlendEquationSeparate(GL_FUNC_ADD, GL_MAX);
        assertArrayEquals(priority, RgbaTextureTestReadback.read(mask, 0, 0, width, height));
        assertTarget(0, 0, viewport);
    }

    private static void installAlternatingTerrain(LevelManager level, int width, int height) {
        var graphics = GameServices.graphics();
        level.level = mock(Level.class);
        when(level.level.getMap()).thenReturn(new Map(2, 1, 1));
        when(level.level.getBackdropColor()).thenReturn(new Palette.Color((byte) 0, (byte) 0, (byte) 96));
        level.tilemapManager = mock(LevelTilemapManager.class);
        when(level.tilemapManager.getBackgroundTilemapWidthTiles()).thenReturn(width / 8);
        level.parallaxManager = new ParallaxManager();
        var palette = new Palette();
        palette.getColor(1).fromSegaFormat(0x000e);
        palette.getColor(2).fromSegaFormat(0x00e0);
        graphics.cachePaletteTexture(palette, 0);
        var pattern = new Pattern();
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 5; x++) pattern.setPixel(x, y, (byte) (1 + ((x + y) & 1)));
        }
        graphics.cachePatternTexture(pattern, 0);
        var tile = graphics.getPatternAtlas().getEntry(0);
        var tilemap = graphics.getTilemapGpuRenderer();
        tilemap.setPatternLookupData(new byte[]{
                (byte) tile.tileX(), (byte) tile.tileY(), (byte) tile.atlasIndex(), -1}, 1);
        // Alternate priorities. Each tile has three transparent columns.
        byte[] foreground = new byte[width / 8 * (height / 8) * 4];
        for (int i = 0; i < foreground.length; i += 4) {
            foreground[i + 1] = (byte) ((i & 4) == 0 ? 0x80 : 0);
            foreground[i + 3] = -1;
        }
        tilemap.setTilemapData(TilemapGpuRenderer.Layer.FOREGROUND, foreground, width / 8, height / 8);
        tilemap.setTilemapData(TilemapGpuRenderer.Layer.BACKGROUND, new byte[foreground.length], width / 8, height / 8);
    }

    private static byte[] terrainPixels(LevelManager level, int[] viewport, boolean host) {
        return terrainPixels(level, viewport, host ? GameMode.LEVEL : null);
    }

    private static byte[] terrainPixels(LevelManager level, int[] viewport, GameMode mode) {
        var graphics = GameServices.graphics();
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        level.drawWithRenderOptions(GameServices.sprites(), LevelManager.LevelRenderOptions.tilesOnly());
        if (mode == null) graphics.flush();
        else Engine.flushSceneCommands(graphics, mode);
        byte[] pixels = new byte[viewport[2] * viewport[3] * 4];
        var buffer = java.nio.ByteBuffer.allocateDirect(pixels.length);
        glReadPixels(viewport[0], viewport[1], viewport[2], viewport[3], GL_RGBA, GL_UNSIGNED_BYTE, buffer);
        buffer.get(pixels);
        return pixels;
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
