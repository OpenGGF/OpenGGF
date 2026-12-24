package com.openggf.game.sonic3k.render;

import com.openggf.Engine;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.graphics.TilemapGpuRenderer;
import com.openggf.level.LevelSpritePresentation;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.tests.rules.RequiresGameModule;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.tools.RgbaTextureTestReadback;
import com.openggf.util.FboHelper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;

@RequiresGameModule(SonicGame.SONIC_3K)
class TestHczPriorityOverlay {
    @Test
    void scaledOverlayAndLogicalMaskAgreeAcrossAScrollSplit() throws Exception {
        var graphics = GameServices.graphics();
        short w = (short) GameServices.configuration().getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
        short h = (short) GameServices.configuration().getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
        int scaledW = w * 3 / 2, scaledH = h * 3 / 2;
        try (var context = PresentationOffscreenTestContext.openConfigured(w, h, ENGINE_CORE)) {
            var target = FboHelper.createColorOnly(scaledW + 24, scaledH + 16, GL_CLAMP_TO_EDGE);
            assertNotNull(target);
            graphics.setHeadlessMode(false);
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                Pattern solid = new Pattern();
                for (int y = 0; y < 8; y++) {
                    for (int x = 0; x < 8; x++) solid.setPixel(x, y, (byte) 1);
                }
                var palette = new Palette();
                palette.setColor(1, new Palette.Color((byte) 255, (byte) 0, (byte) 0));
                graphics.cachePatternTexture(solid, 0);
                graphics.cachePaletteTexture(palette, 0);
                var entry = graphics.getPatternAtlas().getEntry(0);
                var renderer = graphics.getTilemapGpuRenderer();
                renderer.setPatternLookupData(new byte[] {
                        (byte) entry.tileX(), (byte) entry.tileY(), (byte) entry.atlasIndex(), -1}, 1);
                // Repeating high/low tile pair. Only the lower half scrolls by one tile.
                renderer.setTilemapData(TilemapGpuRenderer.Layer.BACKGROUND,
                        new byte[] {0, (byte) 0x80, 0, -1, 0, 0, 0, -1}, 2, 1);
                int[] lines = new int[h];
                Arrays.fill(lines, h / 2, h, 8);
                var scroll = new LevelSpritePresentation.BackgroundScroll(lines, 0, null, 16);
                var effect = new SpecialRenderEffectContext(GameServices.camera(), 0, GameServices.level(), graphics);
                var mask = graphics.getTilePriorityFBO(w, h);
                glBindFramebuffer(GL_FRAMEBUFFER, target.fboId());
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                // Both commands are queued before their destination viewport is installed.
                glViewport(0, 0, w, h);
                HczBgHighPriorityTileRenderer.render(effect, true, false, scroll);
                glViewport(11, 7, scaledW, scaledH);
                graphics.flushWithCamera((short) 0, (short) 0, w, h);
                HczBgHighPriorityTileRenderer.render(effect, true, true, scroll);
                mask.begin();
                try {
                    graphics.flushWithCamera((short) 0, (short) 0, w, h);
                } finally {
                    mask.end();
                }
                for (int half = 0; half < 2; half++) {
                    int y = h / 4 + half * h / 2;
                    byte[] logical = RgbaTextureTestReadback.read(mask.getTextureId(), 0, h - 1 - y, 16, 1);
                    byte[] visible = RgbaTextureTestReadback.read(target.textureId(), 11, 7 + scaledH - 1 - y * 3 / 2, 24, 1);
                    for (int x = 0; x < 24; x++) {
                        int expected = x / 12 == half ? 255 : 0;
                        assertEquals(expected, logical[x * 2 / 3 * 4] & 255, "mask at " + x + "," + y);
                        assertEquals(expected, visible[x * 4] & 255, "overlay at " + x + "," + y);
                    }
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                glBindFramebuffer(GL_FRAMEBUFFER, 0);
                FboHelper.destroy(target);
                graphics.cleanup();
                graphics.initHeadless();
            }
        }
    }
}
