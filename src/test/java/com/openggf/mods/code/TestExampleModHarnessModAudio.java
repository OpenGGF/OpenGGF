package com.openggf.mods.code;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.audio.StreamedMusicPort;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.save.SavePaths;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Opening an example mod's scene with audio installs the mod's own declared sounds, as the
 * engine's boot does, so captures record them; closing the harness removes them again.
 * Before this, every {@code SceneAudio.playSfx(String)} (Eggman's Sky's system voice) failed
 * the session's {@code hasSfx} preflight and was dropped without a log.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestExampleModHarnessModAudio {
    @TempDir Path work;

    @Test
    void audioOpenInstallsTheModsDeclaredSoundsAndCloseRemovesThem() throws Exception {
        var voice = new StreamedMusicPort.SfxRef("eggmans-sky", "voice-systems-online");
        String previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        var previousModule = GameServices.module();
        System.setProperty(SavePaths.ROOT_PROPERTY, work.resolve("saves").toString());
        GameServices.graphics().initHeadless();
        try (var boot = new HeadlessGameBoot(400, 224, 400, 224)) {
            boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
            var audio = GameServices.audio();
            try (var harness = ExampleModHarness.build(Path.of("examples/eggmans-sky"), work.resolve("build"))) {
                var effective = harness.apply(GameServices.module());
                GameModuleRegistry.setCurrent(effective);
                assertFalse(audio.playNamespacedSfx(voice), "no mod sounds before the scene opens");
                harness.open(effective, work.resolve("saves"), 400, 224, true);
                assertTrue(audio.playNamespacedSfx(voice), "the mod's voice clip must reach the session");
            }
            assertFalse(audio.playNamespacedSfx(voice), "closing the harness removes the mod's sounds");
        } finally {
            GameModuleRegistry.setCurrent(previousModule);
            if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
        }
    }
}
