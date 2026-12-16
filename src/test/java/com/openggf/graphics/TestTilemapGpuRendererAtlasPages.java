package com.openggf.graphics;

import com.openggf.level.Level;
import com.openggf.level.LevelGeometry;
import com.openggf.level.LevelTilemapManager;
import com.openggf.level.Pattern;
import com.openggf.level.render.ScenePresentationPass;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.RgbaTextureTestReadback;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryStack;

import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.CORE_41;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
            var scene = new ScenePresentationPass();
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

                var graphics = new GraphicsManager();
                graphics.installLevelAtlas(atlas);
                graphics.setViewport(0, 0, width, height);
                var level = mock(Level.class);
                when(level.getPatternCount()).thenReturn(2);
                var tilemaps = new LevelTilemapManager(
                        new LevelGeometry(level, width, height, width, width, height, 8, 1), graphics, null);
                tilemaps.ensurePatternLookupData();

                renderer.setAtlasSource(graphics::getPatternAtlas);
                renderer.init("shaders/shader_tilemap.glsl");
                renderer.setPatternLookupData(tilemaps.getPatternLookupData(), tilemaps.getPatternLookupSize());
                var descriptors = TilemapGpuRenderer.packWindowDescriptors(new int[] {0, 1, 1, 0});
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
                    renderer.setTilemapData(layer, descriptors, 2, 2);
                    glClearColor(0, 0, 1, 1);
                    glClear(GL_COLOR_BUFFER_BIT);
                    glActiveTexture(GL_TEXTURE8);
                    glBindTexture(GL_TEXTURE_2D, palette);
                    glActiveTexture(GL_TEXTURE0);
                    scene.render(graphics, ScenePresentationPass.Frame.stock(0, 0), null,
                            () -> renderer.render(layer, width, height, 0, 0, width, height,
                                    0, 0, 8, 8, atlas.getTextureId(), palette, 0, -1, true, false, false, height),
                            () -> {}, 0, 0, width, height);
                    assertEquals(GL_TEXTURE0, glGetInteger(GL_ACTIVE_TEXTURE));
                    glActiveTexture(GL_TEXTURE8);
                    assertEquals(palette, glGetInteger(GL_TEXTURE_BINDING_2D), layer + " leaked second atlas binding");
                    glActiveTexture(GL_TEXTURE0);
                    glReadPixels(0, 4, width, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
                    assertEquals(255, Byte.toUnsignedInt(pixels.get(4 * 4)), layer + " page 0 red");
                    assertEquals(0, Byte.toUnsignedInt(pixels.get(4 * 4 + 1)), layer + " page 0 green");
                    assertEquals(0, Byte.toUnsignedInt(pixels.get(12 * 4)), layer + " page 1 red");
                    assertEquals(255, Byte.toUnsignedInt(pixels.get(12 * 4 + 1)), layer + " page 1 green");
                }
                if (isEmbedded()) {
                    // ES has no glGetTexImage. Read each logical plane through an FBO.
                    TilemapSamplingDiagnostics.TextureReader reader =
                            (id, indexed, w, h) -> RgbaTextureTestReadback.read(id, w, h);
                    assertArrayEquals(descriptors, TilemapSamplingDiagnostics.readPlane(
                            renderer.foregroundTextureForDiagnostics(), reader));
                    assertArrayEquals(descriptors, TilemapSamplingDiagnostics.readPlane(
                            renderer.backgroundTextureForDiagnostics(), reader));
                } else {
                    var readback = TilemapSamplingDiagnostics.readTextures(
                            renderer, atlas.getTextureId(), palette,
                            com.openggf.tools.fbzvisual.TilemapTextureReadback::read);
                    assertArrayEquals(descriptors, readback.get("foreground.rgba"));
                    assertArrayEquals(descriptors, readback.get("background.rgba"));
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                scene.cleanup();
                renderer.cleanup();
                atlas.cleanup();
                glDeleteTextures(palette);
            }
        }
    }

    @Test
    void queuedColumnsCanBeCancelledOrPublishedWhileTheLivePlaneKeepsChanging() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(16, 8, CORE_41)) {
            var live = new TilemapTexture(true);
            var incoming = new TilemapTexture(true);
            try {
                var first = TilemapGpuRenderer.packWindowDescriptors(new int[]{1, 2, 3, 4});
                var second = TilemapGpuRenderer.packWindowDescriptors(new int[]{7, 8, 9, 10});
                var destination = TilemapGpuRenderer.packWindowDescriptors(new int[]{9, 4, 2, 5, 1, 6});
                live.upload(first, 2, 2);
                incoming.init(3, 2);
                assertTrue(live.uploadColumnsTo(incoming, destination, 3, 2, 0, 0, 1));
                incoming.cleanup();
                assertArrayEquals(first, TilemapSamplingDiagnostics.readPlane(live, com.openggf.tools.fbzvisual.TilemapTextureReadback::read));

                incoming.init(3, 2);
                assertTrue(live.uploadColumnsTo(incoming, destination, 3, 2, 0, 0, 1));
                assertTrue(live.uploadColumns(second, 2, 2, 0, 0, 2));
                assertTrue(live.uploadColumnsTo(incoming, destination, 3, 2, 1, 1, 2));
                assertArrayEquals(second, TilemapSamplingDiagnostics.readPlane(live, com.openggf.tools.fbzvisual.TilemapTextureReadback::read));

                live.exchangeStorage(incoming);
                incoming.cleanup();
                assertArrayEquals(destination, TilemapSamplingDiagnostics.readPlane(live, com.openggf.tools.fbzvisual.TilemapTextureReadback::read));
                Arrays.fill(destination, (byte) 0);
                assertTrue(live.uploadColumns(destination, 3, 2, 0, 0, 3));
                assertArrayEquals(destination, TilemapSamplingDiagnostics.readPlane(live, com.openggf.tools.fbzvisual.TilemapTextureReadback::read));
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                incoming.cleanup();
                live.cleanup();
            }
        }
    }

    @Test
    void preparedSpritesAppendToWarmUploadsAndReturnThemEvenOnFailure() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(8, 8, CORE_41)) {
            var graphics = new GraphicsManager() {
                @Override PatternAtlas createPatternAtlas(boolean withGl) {
                    return new PatternAtlas(8, 8);
                }
            };
            graphics.setGlInitialized(true);
            var live = graphics.createPatternAtlas(true);
            graphics.installLevelAtlas(live);
            try {
                graphics.cachePatternTexture(solidPattern(1), 0);
                var stream = PatternAtlas.class.getDeclaredField("unpackStream");
                var staging = PatternAtlas.class.getDeclaredField("fullPageUploadBuffer");
                stream.setAccessible(true);
                staging.setAccessible(true);
                var warm = (PixelUnpackStream) stream.get(live);
                var scratch = staging.get(live);
                for (boolean fail : new boolean[]{false, true}) {
                    var next = new PreparedLevelGraphics.Reservation(graphics)
                            .prepare(() -> graphics.cachePatternTexture(solidPattern(2), 0));
                    try {
                        int ticks = 0;
                        while (next.stage(8, 1) != PreparedLevelGraphics.Transfer.COMPLETE) {
                            assertTrue(++ticks <= 8, "single-tile atlas failed to finish staging");
                        }
                        long before = warm.reserve(0); // Observe the aligned cursor without advancing it.
                        assertTrue(before > 0);
                        var interrupted = new IllegalStateException("Interrupted sprite table");
                        Runnable prepare = () -> next.prepareSpriteTable(() -> {
                            graphics.beginPatternAtlasBatch();
                            try { graphics.updatePatternTexture(solidPattern(3), 0); }
                            finally { graphics.endPatternAtlasBatch(); }
                            if (fail) throw interrupted;
                        });
                        if (fail) assertSame(interrupted, assertThrows(IllegalStateException.class, prepare::run));
                        else prepare.run();
                        assertSame(live, graphics.getPatternAtlas());
                        assertEquals(before + PixelUnpackStream.OFFSET_ALIGNMENT, warm.reserve(0));
                        assertNull(staging.get(next.atlas), "no second staging buffer");
                        assertEquals(3, com.openggf.tools.fbzvisual.TilemapTextureReadback.read(next.atlas.getTextureId(), true)[0]);
                    } finally {
                        next.discard();
                    }
                    assertSame(warm, stream.get(live));
                    assertSame(scratch, staging.get(live));
                    assertEquals(1, com.openggf.tools.fbzvisual.TilemapTextureReadback.read(live.getTextureId(), true)[0]);
                    assertEquals(GL_NO_ERROR, glGetError());
                }
            } finally {
                live.cleanup();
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
