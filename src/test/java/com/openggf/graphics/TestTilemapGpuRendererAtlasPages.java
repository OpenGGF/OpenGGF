package com.openggf.graphics;

import com.openggf.level.Level;
import com.openggf.level.LevelGeometry;
import com.openggf.level.LevelTilemapManager;
import com.openggf.level.Pattern;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryStack;

import java.util.Arrays;

import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.opengl.GL11.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestTilemapGpuRendererAtlasPages {
    @Test
    void levelLookupSelectsThePageForBothForegroundAndBackground() throws Exception {
        int width = 16;
        int height = 8;
        try (var context = PresentationOffscreenTestContext.openConfigured(width, height, CORE_41);
             var stack = MemoryStack.stackPush()) {
            var atlas = new PatternAtlas(8, 8);
            var renderer = new TilemapGpuRenderer(width);
            int palette = glGenTextures();
            try {
                atlas.init();
                atlas.beginBatch();
                var first = atlas.cachePattern(solidPattern(1), 0);
                var second = atlas.cachePattern(solidPattern(2), 1);
                atlas.endBatch();
                assertEquals(0, first.atlasIndex());
                assertEquals(1, second.atlasIndex());
                assertEquals(first.slot(), second.slot(), "only the page byte differs");

                var graphics = mock(GraphicsManager.class);
                when(graphics.getPatternAtlas()).thenReturn(atlas);
                when(graphics.getPatternAtlasEntry(0)).thenReturn(first);
                when(graphics.getPatternAtlasEntry(1)).thenReturn(second);
                var level = mock(Level.class);
                when(level.getPatternCount()).thenReturn(2);
                var tilemaps = new LevelTilemapManager(
                        new LevelGeometry(level, width, height, width, width, height, 8, 1), graphics, null);
                tilemaps.ensurePatternLookupData();

                renderer.setAtlasSource(graphics::getPatternAtlas);
                renderer.init("shaders/shader_tilemap.glsl");
                renderer.setPatternLookupData(tilemaps.getPatternLookupData(), tilemaps.getPatternLookupSize());
                var descriptors = TilemapGpuRenderer.packWindowDescriptors(new int[] {0, 1});
                var colors = stack.calloc(16 * 4 * 4);
                colors.put(4, (byte) 255).put(7, (byte) 255);
                colors.put(9, (byte) 255).put(11, (byte) 255);
                glBindTexture(GL_TEXTURE_2D, palette);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 4, 0, GL_RGBA, GL_UNSIGNED_BYTE, colors);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);

                glViewport(0, 0, width, height);
                var pixels = stack.malloc(width * 4);
                for (var layer : TilemapGpuRenderer.Layer.values()) {
                    renderer.setTilemapData(layer, descriptors, 2, 1);
                    glClearColor(0, 0, 1, 1);
                    glClear(GL_COLOR_BUFFER_BIT);
                    renderer.render(layer, width, height, 0, 0, width, height,
                            0, 0, 8, 8, atlas.getTextureId(), palette, 0, -1, true, false, false, height);
                    glReadPixels(0, 4, width, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    assertEquals(255, Byte.toUnsignedInt(pixels.get(4 * 4)), layer + " page 0 red");
                    assertEquals(0, Byte.toUnsignedInt(pixels.get(4 * 4 + 1)), layer + " page 0 green");
                    assertEquals(0, Byte.toUnsignedInt(pixels.get(12 * 4)), layer + " page 1 red");
                    assertEquals(255, Byte.toUnsignedInt(pixels.get(12 * 4 + 1)), layer + " page 1 green");
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                renderer.cleanup();
                atlas.cleanup();
                glDeleteTextures(palette);
            }
        }
    }

    private static Pattern solidPattern(int index) {
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_ROM];
        Arrays.fill(pixels, (byte) ((index << 4) | index));
        var pattern = new Pattern();
        pattern.fromSegaFormat(pixels);
        return pattern;
    }
}
