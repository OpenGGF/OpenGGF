package com.openggf;

import com.openggf.control.NativeTouchMenu;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.patch.PatchContext;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModBackedGamePatch;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class TestModSceneTitleReturn {
    private static final Bk2FrameInput START = new Bk2FrameInput(0, 0, 0, true, "Start");

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void sonic2RevealsTitleAndAcceptsStart() throws Exception {
        checkTitle("s2", RomTestUtils.ensureSonic2RomAvailable().toPath(), GameMode.TITLE_CARD);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void sonic1RevealsTitleAndAcceptsStart() throws Exception {
        checkTitle("s1", RomTestUtils.ensureSonic1RomAvailable().toPath(), GameMode.TITLE_CARD);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void sonic3kRevealsTitleAndAcceptsStart() throws Exception {
        checkTitle("s3k", RomTestUtils.ensureSonic3kRomAvailable().toPath(), GameMode.DATA_SELECT);
    }

    private static void checkTitle(String game, Path rom, GameMode destination) throws Exception {
        var plan = ModContextTestAccess.freezeWithStartupScene("test-title", game, () -> new ModScene() {
            @Override public void enter(SceneContext ctx) { }
            @Override public void update(SceneContext ctx) {
                if (ctx.buttonPressed(SceneButtons.START)) ctx.exitToGameTitle();
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { canvas.clear(0x102039); }
        });
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                owners -> new ModStateSaveResult.Saved(), owners -> { });
        var patch = new ModBackedGamePatch(plan, boundary);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "none", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(base -> patch.apply(base,
                    new PatchContext(source -> { throw new AssertionError(source); }, GameServices.configuration())));
            session.startAtTitle();
            session.boot(rom, 0, 0, settings);
            var loop = session.loop();

            // Use the same launcher and fade callbacks as a registered scene on game startup.
            assertTrue(ModSceneLauncher.openStartupScene(loop, GameServices.configuration(), null,
                    GameServices.graphics(), 320, 224));
            for (int i = 0; i < 90 && loop.resolveFadeManager().isActive(); i++) session.step(null);
            assertEquals(GameMode.MOD_SCENE, loop.getCurrentGameMode());

            session.step(START);
            for (int i = 0; i < 90 && loop.getCurrentGameMode() == GameMode.MOD_SCENE; i++) session.step(null);
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
            var title = loop.getTitleScreenProvider();
            for (int i = 0; i < 1200 && !ready(title); i++) session.step(null);
            assertTrue(ready(title), "title did not reach its interactive state");

            // The title can be ACTIVE and processing Start behind an opaque host fade.
            int[] pixels = session.render().pixels();
            assertTrue(Arrays.stream(pixels).anyMatch(pixel -> pixel != pixels[0]),
                    () -> "blank title, host fade " + loop.resolveFadeManager().getState());

            session.step(START);
            for (int i = 0; i < 180 && loop.getCurrentGameMode() == GameMode.TITLE_SCREEN; i++) session.step(null);
            assertEquals(destination, loop.getCurrentGameMode(), "Start must leave the title");
        }
    }

    private static boolean ready(TitleScreenProvider title) {
        return title instanceof NativeTouchMenu menu ? menu.showsChoices()
                : title.getState() == TitleScreenProvider.State.ACTIVE;
    }
}
