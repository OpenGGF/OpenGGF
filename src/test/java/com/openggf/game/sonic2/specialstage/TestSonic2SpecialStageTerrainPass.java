package com.openggf.game.sonic2.specialstage;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Palette;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL33.*;

class TestSonic2SpecialStageTerrainPass {
    @Test
    void paletteUploadAndRetirementPreserveTheCallersTextureUnitAndSamplers() {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setGlInitialized(true);
            var terrain = new Sonic2SpecialStageTerrainPass(graphics);
            int paletteSampler = glGenSamplers();
            int shadowSampler = glGenSamplers();
            try {
                glBindSampler(0, paletteSampler);
                glBindSampler(6, shadowSampler);
                glActiveTexture(GL_TEXTURE2);
                assertEquals(GL_NO_ERROR, glGetError());

                try {
                    Palette[] lines = {new Palette(), new Palette(), new Palette(), new Palette()};
                    terrain.preparePaletteBank(lines);
                    assertTrue(glIsTexture(graphics.getCombinedPaletteTextureId()));
                    assertSamplerState(paletteSampler, shadowSampler);
                } finally {
                    terrain.cleanup();
                }
                assertSamplerState(paletteSampler, shadowSampler);
            } finally {
                glDeleteSamplers(paletteSampler);
                glDeleteSamplers(shadowSampler);
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    private static void assertSamplerState(int palette, int shadow) {
        assertEquals(GL_NO_ERROR, glGetError());
        assertEquals(GL_TEXTURE2, glGetInteger(GL_ACTIVE_TEXTURE));
        glActiveTexture(GL_TEXTURE0);
        assertEquals(palette, glGetInteger(GL_SAMPLER_BINDING));
        glActiveTexture(GL_TEXTURE6);
        assertEquals(shadow, glGetInteger(GL_SAMPLER_BINDING));
        glActiveTexture(GL_TEXTURE2);
        assertEquals(GL_NO_ERROR, glGetError());
    }
}
