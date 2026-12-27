package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.mods.code.ExampleModHarness;
import com.openggf.sprites.render.HostedSignpost;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static com.openggf.graphics.PaletteFadePresentation.Mode.*;
import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Compare the launchBehind scene HUD with the plain RunHost timer on the same cartridge. */
class TestHostedSceneFade extends BossRushSceneFixture {
    @ParameterizedTest
    @ValueSource(strings = {"tractor-factor", "act-practice"})
    @RequiresRom(SonicGame.SONIC_1)
    void screenAndPaletteFadesCoverBothKindsOfHostedHud(String mod) throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                     PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            try {
                boot(true, List.of("s1"));
                try (var example = ExampleModHarness.build(Path.of("examples", mod), temp.resolve("mod"))) {
                    boolean behind = mod.equals("tractor-factor");
                    engine.openTitleEntryScene(example.titleEntry(), List.of("s1"));
                    for (int i = 0; i < 98; i++) tick();
                    if (behind) enter(); // Leave the tractor title for the shed.
                    enter();
                    advanceUntil(() -> loop.getCurrentGameMode() == GameMode.LEVEL, 480, "Green Hill");
                    for (int i = 0; i < 60; i++) tick();
                    var graphics = GameServices.graphics();
                    var fade = loop.resolveFadeManager();
                    assertFalse(fade.isActive());
                    var live = overlay(0);
                    assertTrue(Arrays.stream(live).anyMatch(c -> (c & 0xffffff) != 0), "visible gauge or timer");

                    fade.holdBlack();
                    assertSolid(overlay(1), 0);
                    fade.cancel();
                    assertArrayEquals(live, overlay(0), "resume the same picture after the screen fade");

                    // A native palette change may have been requested but not displayed yet.
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    graphics.setPaletteFadePresentation(FROM_BLACK, 0, PaletteFadePresentation.LINES_1_TO_3);
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    assertArrayEquals(live, overlay(0), "Green Hill leaves the HUD line uncovered");
                    graphics.setPaletteFadePresentation(TO_BLACK, PaletteFadePresentation.COLOR_STEPS,
                            PaletteFadePresentation.ALL_LINES);
                    assertArrayEquals(live, overlay(0), "pending fade should not get ahead of the player");
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    assertSolid(overlay(0), 0);
                    graphics.setPaletteFadePresentation(FROM_WHITE, 0, PaletteFadePresentation.ALL_LINES);
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    assertSolid(overlay(1), 0xffffff);
                    graphics.clearPaletteFadePresentation();
                    PaletteUploadPresentation.release(graphics);
                    assertArrayEquals(live, overlay(0));

                    var owner = player().getSpriteRenderer();
                    var face = HostedSignpost.faceOf(owner);
                    assertEquals(behind, face != null);
                    GameServices.level().getTransitions().requestHostReturn();
                    advanceUntil(() -> !loop.hostedRuns.isActive(), 8, "act returns to host");
                    if (behind) assertSame(face, HostedSignpost.faceOf(owner));
                    assertArrayEquals(live, overlay(0), "the final timer or gauge stays on the level");
                    loop.modSceneHost.windowFocusChanged(false);
                    loop.modSceneHost.windowFocusChanged(true);
                    assertArrayEquals(live, overlay(0), "focus loss cannot erase the result picture");
                    advanceUntil(() -> loop.getCurrentGameMode() == GameMode.MOD_SCENE, 60, "back at scene");
                    assertNull(HostedSignpost.faceOf(owner));
                    assertFalse(loop.hostedRuns.hasResultOverlay());
                    assertTrue(example.findings().isEmpty(), () -> example.findings().toString());
                }
            } finally {
                close();
                GraphicsManager.getInstance().cleanup();
            }
        }
    }

    private void enter() throws Exception {
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_PRESS);
        tick();
        input.handleKeyEvent(GLFW_KEY_ENTER, GLFW_RELEASE);
        tick();
    }

    private int[] overlay(float backdrop) {
        glClearColor(backdrop, backdrop, backdrop, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        Engine.renderOverlayAndFade(loop, GameServices.graphics().getUiRenderPipeline());
        assertEquals(GL_NO_ERROR, glGetError());
        return captureViewport().pixels();
    }

    private static void assertSolid(int[] pixels, int expected) {
        for (int i = 0; i < pixels.length; i++) {
            if ((pixels[i] & 0xffffff) != expected) {
                fail("At (%d,%d) expected %06x, got %08x".formatted(i % WIDTH, i / WIDTH, expected, pixels[i]));
            }
        }
    }
}
