package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameStateManager;
import com.openggf.game.MenuChrome;
import com.openggf.game.RomDetectionService;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RenderContext;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.level.objects.HudRenderManager;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.LevelOverlayCanvas;
import com.openggf.net.client.RemoteGhostRegistry;
import com.openggf.tools.PresentationOffscreenTestContext;
import openggf.timeattack.TimeAttackHud;
import openggf.timeattack.TimeAttackHudState;
import openggf.timeattack.mp.HudTextLayout;
import openggf.timeattack.mp.MultiplayerHudRenderer;
import openggf.timeattack.mp.MultiplayerHudState;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.opengl.GL11.*;
import static org.mockito.Mockito.*;

@Isolated
class TestHostedRunOverlay {
    private static final int HEIGHT = 224;
    private static final MultiplayerHudState RUNNING = new MultiplayerHudState(
            true, "RUNNING", 120_000, 0, List.of(), List.of("Rival: Good luck!"), false, null, 2,
            List.of(new RemoteGhostRegistry.FarPlayer(1, "Rival", "sonic", 48, 0, 1)),
            "OPEN", List.of(), List.of(), 0, null, List.of(), -1);

    @TempDir Path directory;

    @ParameterizedTest
    @EnumSource(WidescreenAspect.class)
    void roomAndMinimapUseTheProjectionWhileTheSimulationStaysNative(WidescreenAspect aspect) throws Exception {
        int width = aspect.pixelWidth();
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.setConfigValue(SonicConfiguration.WIDESCREEN_DRAW_MODE, "NATIVE");
        config.resolveDisplayAspect();
        var previous = EngineServices.current();
        var graphics = new GraphicsManager();
        try (var context = PresentationOffscreenTestContext.openConfigured(
                    width, HEIGHT, PresentationOffscreenTestContext.LegacyProfile.CORE_41);
             var sessions = mockStatic(SessionManager.class)) {
            var loop = new GameLoop(new EngineContext(config, graphics, mock(AudioManager.class),
                    mock(RomManager.class), mock(PerformanceProfiler.class), mock(DebugOverlayManager.class),
                    mock(PlaybackDebugManager.class), mock(RomDetectionService.class),
                    mock(CrossGameFeatureProvider.class)));
            var camera = new Camera(config);
            assertEquals(320, camera.getWidth(), "Native widescreen must leave simulation width alone");
            SuspensionTestAccess.set(loop, "camera", camera);
            graphics.init("shaders/shader_the_hedgehog.glsl");
            graphics.setViewport(0, 0, width, HEIGHT);
            graphics.setProjectionWidth(width);
            graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, width, 0, HEIGHT));
            glViewport(0, 0, width, HEIGHT);
            glDisable(GL_DITHER);

            var hud = new HudRenderManager(graphics, camera, mock(GameStateManager.class));
            graphics.getUiRenderPipeline().setHudRenderManager(hud);
            RunHost host = new RunHost() {
                @Override public void drawOverlay(LevelOverlayCanvas canvas) {
                    TimeAttackHud.draw(canvas, new TimeAttackHudState(true, 3210, 3500, -120, false, false));
                    MultiplayerHudRenderer.render(canvas, RUNNING, 8192, 1600, true);
                }
            };
            loop.hostedRuns.begin(new RunSpec("s2", 0, 0, "sonic", GameplayRunPolicy.isolatedAct()), host);

            try {
                for (String anchor : List.of("DEFAULT", "LEFT_EDGE")) {
                    config.setConfigValue(SonicConfiguration.DISPLAY_HUD_ANCHOR, anchor);
                    HudProfileAccess.applyDisplaySettings(hud, config);
                    int origin = anchor.equals("LEFT_EDGE") ? 0 : (width - 320) / 2;
                    drawStockHudReference(graphics, width, origin);
                    var before = ScreenshotCapture.captureFramebuffer(width, HEIGHT);

                    loop.renderHostedRunOverlay();
                    var after = ScreenshotCapture.captureFramebuffer(width, HEIGHT);
                    if (width == 528 || width == 800) {
                        ScreenshotCapture.savePNG(after, directory.resolve("room-" + width + "-" + anchor + ".png"));
                    }
                    var room = MultiplayerHudRenderer.layout(width, HEIGHT, RUNNING, 1600, false);
                    assertEquals(HudTextLayout.ACCENT, after.argb(room.x(), room.y()), "room reaches the right lane");
                    assertNotEquals(before.argb(width - 5, 4), after.argb(width - 5, 4), "room ends at right margin");
                    assertEquals(before.argb(width - 4, 4), after.argb(width - 4, 4));
                    assertNotEquals(before.argb(width - 5, 220), after.argb(width - 5, 220), "minimap reaches right margin");
                    assertEquals(before.argb(width - 4, 220), after.argb(width - 4, 220));
                    for (int y = 0; y < 40; y++) {
                        for (int x = origin; x <= origin + MenuChrome.GAMEPLAY_HUD_RIGHT; x++) {
                            assertEquals(before.argb(x, y), after.argb(x, y), "stock HUD pixel at " + x + "," + y);
                        }
                    }
                    assertEquals(HudTextLayout.ACCENT, after.argb(origin + 10, 42), "BEST follows the native HUD");

                    if (width == camera.getWidth()) {
                        drawStockHudReference(graphics, width, origin);
                        host.drawOverlay(new LevelOverlayCanvas(graphics, camera.getWidth(), camera.getHeight()));
                        graphics.flushScreenSpace();
                        var nativeReference = ScreenshotCapture.captureFramebuffer(width, HEIGHT);
                        assertArrayEquals(nativeReference.pixels(), after.pixels(), "native output matches the camera-sized canvas");
                    }
                }
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                loop.hostedRuns.end(RunEndReason.LEFT);
                graphics.cleanup();
                RenderContext.reset();
            }
        } finally {
            EngineServices.configure(previous);
        }
    }

    private static void drawStockHudReference(GraphicsManager graphics, int width, int origin) {
        glClearColor(0.19f, 0.31f, 0.39f, 1f);
        glClear(GL_COLOR_BUFFER_BIT);
        // Stock HUD reference ink, using the two native rows' screen positions.
        var reference = new LevelOverlayCanvas(graphics, width, HEIGHT);
        CompactFont.draw(reference, "TIME  0:12.34", origin + 16, 8, 1, HudTextLayout.GOLD);
        CompactFont.draw(reference, "RINGS      09", origin + 16, 24, 1, HudTextLayout.GOLD);
        graphics.flushScreenSpace();
    }
}
