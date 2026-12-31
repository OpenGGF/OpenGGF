package com.openggf.mods.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.audio.NativeMusicOverridePort;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.rewind.SmpsSourceDescriptor;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.save.SavePaths;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

/**
 * Opening an example mod's scene with audio installs the mod's own declared sounds, as the
 * engine's boot does, so captures record them; closing the harness removes them again.
 * Before this, every {@code SceneAudio.playSfx(String)} (Eggman's Sky's system voice) failed
 * the session's {@code hasSfx} preflight and was dropped without a log.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestExampleModHarnessModAudio {
    @TempDir Path work;

    private String previousSaveRoot;
    private GameModule previousModule;
    private int previousProjectionWidth;
    private HeadlessGameBoot boot;

    @BeforeEach
    void bootEngine() throws Exception {
        previousSaveRoot = System.getProperty(SavePaths.ROOT_PROPERTY);
        previousModule = GameServices.module();
        previousProjectionWidth = GameServices.graphics().getProjectionWidth();
        System.setProperty(SavePaths.ROOT_PROPERTY, work.resolve("saves").toString());
        GameServices.graphics().initHeadless();
        boot = new HeadlessGameBoot(400, 224, 400, 224);
        boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
    }

    @AfterEach
    void closeEngine() {
        try {
            if (boot != null) boot.close();
        } finally {
            GameServices.graphics().setProjectionWidth(previousProjectionWidth);
            GameModuleRegistry.setCurrent(previousModule);
            if (previousSaveRoot == null) System.clearProperty(SavePaths.ROOT_PROPERTY);
            else System.setProperty(SavePaths.ROOT_PROPERTY, previousSaveRoot);
        }
    }

    @Test
    void audioOpenInstallsTheModsDeclaredSoundsAndCloseRemovesThem() throws Exception {
        var voice = new StreamedMusicPort.SfxRef("eggmans-sky", "voice-systems-online");
        var audio = GameServices.audio();
        try (var harness = ExampleModHarness.build(Path.of("examples/eggmans-sky"), work.resolve("build"))) {
            var effective = harness.apply(GameServices.module());
            GameModuleRegistry.setCurrent(effective);
            assertFalse(audio.playNamespacedSfx(voice), "no mod sounds before the scene opens");
            harness.open(effective, work.resolve("saves"), 400, 224, true);
            assertTrue(audio.playNamespacedSfx(voice), "the mod's voice clip must reach the session");
        }
        assertFalse(audio.playNamespacedSfx(voice), "closing the harness removes the mod's sounds");
    }

    @Test
    void capturePreparesCharacterMusicWithStockRomVoices() throws Exception {
        // This character patch has no startup scene. Its portable songs use the player's FM voices.
        var example = ExampleModHarness.compile(Path.of("examples/mica-and-talon"), work.resolve("build"));
        try (var audio = ExampleModHarness.prepareModAudio(example.repository(), GameServices.module().getGameCode())) {
            var title = new StreamedMusicPort.TrackRef("mica-and-talon", "sunshine-s3k");
            assertNotNull(NativeMusicOverridePort.find(audio.streamedMusicPort(), title));
        }
    }

    @Test
    void threeIslandsVictoryLoopsThePackagedScoreUntilReturningToTheField() throws Exception {
        try (var harness = ExampleModHarness.build(Path.of("examples/three-islands"), work.resolve("build"))) {
            var effective = harness.apply(GameServices.module());
            GameModuleRegistry.setCurrent(effective);
            harness.open(effective, work.resolve("saves"), 400, 224, true);
            var audio = GameServices.audio();
            audio.beginCaptureMode(audio.outputSampleRate(), audio.presentationFrameRate());
            try {
                advance(harness, 1);
                assertTrue(harness.debugJump("battle:aiz:rhinobot"));
                advance(harness, 2);
                assertEquals(0x18, music().id());
                assertTrue(harness.debugJump("win"));
                advance(harness, 2);
                var victory = music();
                assertEquals(SmpsSourceDescriptor.Kind.PACKAGE_MUSIC, victory.kind());
                assertEquals("three-islands:victory", victory.name());

                // Wait beyond the four-second intro and one full 6.4-second pass.
                advance(harness, 11 * audio.presentationFrameRate());
                assertEquals(victory, music());
                harness.press(GLFW.GLFW_KEY_ENTER);
                advance(harness, 2);
                assertEquals(SmpsSourceDescriptor.Kind.BASE_MUSIC, music().kind());
                assertEquals(0x01, music().id(), "Angel Island Act 1");
                assertTrue(harness.findings().isEmpty(), () -> harness.findings().toString());
            } finally {
                audio.endCaptureMode();
            }
        }
    }

    private static void advance(ExampleModHarness harness, int ticks) {
        var audio = GameServices.audio();
        short[] packet = new short[2 * (audio.outputSampleRate() / audio.presentationFrameRate() + 64)];
        for (int i = 0; i < ticks; i++) {
            harness.tick();
            HeadlessGameBoot.presentHeadlessOuterAudioFrame();
            audio.drainCaptureFrame(packet);
        }
    }

    private static SmpsSourceDescriptor music() {
        return GameServices.audio().captureLogicalSnapshot().presentation().smpsLogical().sequencers().stream()
                .filter(entry -> !entry.sfx()).findFirst().orElseThrow().source();
    }
}
