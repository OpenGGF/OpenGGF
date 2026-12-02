package com.openggf;

import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.data.RomIdentity;
import com.openggf.game.BuiltInNativeExtras;
import com.openggf.game.GameMode;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic3k.bluespheres.S3kBlueSpheresScreen;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.glfw.GLFW.*;

class TestBlueSpheresLockOnLaunch {
    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"sonic1.rev00.rom.path", "sonic1.rom.path"})
    @RequiresRom(SonicGame.SONIC_1)
    void launchesLevelOneFromExtrasWithNoSonic3(String revisionProperty) throws Exception {
        var config = isolatedCatalogue();
        config.setConfigValue(SonicConfiguration.KNUCKLES_IN_SONIC_2_ROM, suppliedRom("kis2.rom.path"));
        config.setConfigValue(SonicConfiguration.SONIC_1_ROM, suppliedRom(revisionProperty));
        var previous = EngineServices.current();
        var context = new EngineContext(config, previous.graphics(), previous.audio(), previous.roms(),
                previous.profiler(), previous.debugOverlay(), previous.playbackDebug(),
                previous.romDetection(), previous.crossGameFeatures());
        try (var boot = new HeadlessGameBoot(320, 224, context)) {
            var engine = new Engine(context);
            var input = new InputHandler();
            try {
                engine.initializeConfiguredHeadlessSession(input, new NullAudioBackend());
                assertTrue(context.roms().isLogicalRomAvailable(RomIdentity.SK));
                assertFalse(context.roms().isLogicalRomAvailable(RomIdentity.S3K));
                var loop = engine.getGameLoop();
                steps(loop, context, 60);
                tap(loop, context, input, GLFW_KEY_UP);
                tap(loop, context, input, GLFW_KEY_RIGHT);
                tap(loop, context, input, GLFW_KEY_RIGHT);
                tap(loop, context, input, GLFW_KEY_ENTER);
                assertTrue(offersBlueSpheres(context),
                        "S&K + Sonic 1 unlocks the Blue Spheres Extras entry");
                tap(loop, context, input, GLFW_KEY_ENTER);
                steps(loop, context, 120);

                assertEquals(GameMode.BLUE_SPHERES, loop.getCurrentGameMode());
                var screen = assertInstanceOf(S3kBlueSpheresScreen.class, loop.getNativeMenuScreen());
                assertEquals("TITLE", screen.phaseName());
                assertEquals(0, screen.level(), "the ROM displays internal level 0 as level 1");
                assertEquals(0x200000, context.roms().getRom().getSize(), "the active ROM is the S&K window");

                tap(loop, context, input, config.getInt(SonicConfiguration.JUMP));
                steps(loop, context, 40);
                tap(loop, context, input, config.getInt(SonicConfiguration.START));
                steps(loop, context, 90);
                assertEquals(GameMode.SPECIAL_STAGE, loop.getCurrentGameMode());
            } finally {
                var hub = engine.getMasterTitleScreen();
                if (hub != null) hub.cleanup();
                engine.getGameLoop().resetModuleScopedProviders();
                engine.closeConfiguredHeadlessSession();
                context.roms().close();
                context.graphics().cleanup();
            }
        } finally {
            EngineServices.configure(previous);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonic2.rev00.rom.path", "sonic2.rom.path", "kis2.rom.path", "s3k.rom.path"})
    @RequiresRom(SonicGame.SONIC_3K)
    void otherCartridgesCannotAdvertiseBlueSpheres(String otherCartridgeProperty) {
        var previous = EngineServices.current();
        var config = isolatedCatalogue();
        String lockedOn = RomTestUtils.ensureSonic3kRomAvailable().getAbsolutePath();
        config.setConfigValue(SonicConfiguration.SONIC_3K_ROM, lockedOn);
        var context = new EngineContext(config, previous.graphics(), previous.audio(), previous.roms(),
                previous.profiler(), previous.debugOverlay(), previous.playbackDebug(),
                previous.romDetection(), previous.crossGameFeatures());
        EngineServices.configure(context);
        try {
            assertTrue(context.roms().isLogicalRomAvailable(RomIdentity.S3K));
            assertFalse(offersBlueSpheres(context), "no Sonic 1 is configured");
            // An explicit path with the wrong identity resolves as a whole file in the catalogue.
            config.setConfigValue(SonicConfiguration.SONIC_1_ROM, suppliedRom(otherCartridgeProperty));
            assertFalse(offersBlueSpheres(context),
                    "a non-Sonic 1 dump in the Sonic 1 slot cannot advertise Blue Spheres");
        } finally {
            EngineServices.configure(previous);
        }
    }

    private static boolean offersBlueSpheres(EngineContext context) {
        return BuiltInNativeExtras.available(context.roms()).stream()
                .anyMatch(extra -> extra.id().equals("blue-spheres"));
    }

    private SonicConfigurationService isolatedCatalogue() {
        var config = SonicConfigurationService.createStandalone(directory);
        config.setConfigValue(SonicConfiguration.ROMS_DIRECTORY, directory.toString());
        config.setConfigValue(SonicConfiguration.SONIC_1_ROM, "");
        config.setConfigValue(SonicConfiguration.SONIC_2_ROM, "");
        config.setConfigValue(SonicConfiguration.SONIC_3K_ROM, "");
        config.setConfigValue(SonicConfiguration.MASTER_TITLE_SCREEN_ON_STARTUP, true);
        config.setConfigValue(SonicConfiguration.SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
        config.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
        config.setConfigValue(SonicConfiguration.SETUP_GUIDE, "skipped");
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        return config;
    }

    private static String suppliedRom(String property) {
        String path = System.getProperty(property);
        assumeTrue(path != null && Files.isRegularFile(Path.of(path)), property + " is required");
        return path;
    }

    private static void tap(GameLoop loop, EngineContext context, InputHandler input, int key) {
        input.handleKeyEvent(key, GLFW_PRESS);
        steps(loop, context, 1);
        input.handleKeyEvent(key, GLFW_RELEASE);
        steps(loop, context, 1);
    }

    private static void steps(GameLoop loop, EngineContext context, int count) {
        for (int frame = 0; frame < count; frame++) {
            loop.step();
            loop.resolveFadeManager().update();
            context.graphics().runPendingRenderThreadTasks();
        }
    }
}
