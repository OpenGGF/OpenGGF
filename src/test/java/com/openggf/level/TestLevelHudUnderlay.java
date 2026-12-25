package com.openggf.level;

import com.openggf.Engine;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.tests.rules.RequiresGameModule;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@RequiresGameModule(SonicGame.SONIC_3K)
class TestLevelHudUnderlay {
    @Test
    void hudReentersTheLevelViewportAfterAScreenSpaceUnderlay() throws Exception {
        var level = GameServices.level();
        var graphics = GameServices.graphics();
        var originalLevel = level.level;
        int width = level.cachedScreenWidth, height = level.cachedScreenHeight;
        int[] viewport = {3, 5, width - 6, height - 10};
        var options = new LevelManager.LevelRenderOptions(false, false, false, true, false, false, false);
        try (var context = PresentationOffscreenTestContext.openConfigured(width, height, ENGINE_CORE)) {
            graphics.setHeadlessMode(false);
            try {
                graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                SpriteSatInternalAccess.allowDefaultStencilReuse(graphics);
                level.level = mock(Level.class);
                var order = new ArrayList<String>();
                Runnable draw = () -> {
                    graphics.setViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                    glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                    level.drawWithRenderOptions(GameServices.sprites(), options);
                };
                Runnable card = () -> {
                    graphics.registerCommand((x, y, w, h) -> {
                        assertArrayEquals(viewport, GraphicsSceneInternalAccess.ownedSceneViewport(graphics));
                        order.add("level");
                    });
                    GraphicsSceneInternalAccess.flushHostScene(graphics);
                    graphics.resetForFixedFunction();
                    graphics.registerCommand((x, y, w, h) -> {
                        assertEquals(0, x);
                        assertEquals(0, y);
                        assertNull(GraphicsSceneInternalAccess.ownedSceneViewport(graphics));
                        order.add("card");
                    });
                    graphics.flushScreenSpace();
                    // The host can publish a different viewport between the two passes.
                    graphics.setViewport(0, 0, width, height);
                    glViewport(0, 0, width, height);
                };
                assertTrue(LevelHudUnderlay.draw(level, draw, card));
                SpriteSatInternalAccess.withNativeOwnership(graphics, () ->
                        graphics.registerCommand((x, y, w, h) -> {
                            assertArrayEquals(new int[]{0, 0, width, height},
                                    GraphicsSceneInternalAccess.ownedSceneViewport(graphics));
                            order.add("hud");
                        }));
                GraphicsSceneInternalAccess.flushHostScene(graphics);
                assertEquals(List.of("level", "card", "hud"), order);

                // A private target bound after the card still belongs to the caller.
                int read = glGenFramebuffers();
                try {
                    assertTrue(LevelHudUnderlay.draw(level, draw, card));
                    glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
                    graphics.registerCommand((x, y, w, h) ->
                            assertNull(GraphicsSceneInternalAccess.ownedSceneViewport(graphics)));
                    GraphicsSceneInternalAccess.flushHostScene(graphics);
                    assertEquals(read, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
                } finally {
                    glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
                    glDeleteFramebuffers(read);
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                level.level = originalLevel;
                graphics.cleanup();
                graphics.initHeadless();
            }
        }
    }
}
