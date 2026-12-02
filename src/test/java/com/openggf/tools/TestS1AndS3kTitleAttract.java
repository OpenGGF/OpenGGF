package com.openggf.tools;

import com.openggf.GameLoop;
import com.openggf.InputBindingFactory;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.TitleScreenProvider.State;
import com.openggf.game.internal.LevelDemoPlayback;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic1.specialstage.Sonic1SpecialStageProvider;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageManager;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class TestS1AndS3kTitleAttract {
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void s1LaunchesOnThe406thTitleWait() throws Exception {
        withTitle(false, visit -> visit.launch(false));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void s3kLaunchesOnThe900thTitleWaitIncludingTheIntroAnimation() throws Exception {
        withTitle(true, visit -> visit.launch(true));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void s1PlaysTheRomDemoAndReturnsToSega() throws Exception {
        withTitle(false, visit -> verifyFullLevelDemo(visit, false));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void s3kPlaysTheRomDemoAndReturnsToTheTitleProgram() throws Exception {
        withTitle(true, visit -> verifyFullLevelDemo(visit, true));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void s1StartAbortsToSonicTeamPresents() throws Exception {
        withTitle(false, visit -> {
            visit.launch(false);
            visit.startDuringLevel();
            assertEquals(State.INTRO_TEXT_FADE_IN, visit.titleState());
        });
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void s3kStartAbortsToTheTitleProgram() throws Exception {
        withTitle(true, visit -> {
            visit.launch(true);
            visit.startDuringLevel();
            assertEquals(State.INTRO_TEXT_FADE_IN, visit.titleState());
        });
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void s1CycleIncludesTheDedicatedSpecialStageStreamAndWraps() throws Exception {
        withTitle(false, visit -> {
            for (int zone : new int[] {0, 2, 4}) {
                visit.launch(false);
                assertEquals(zone, GameServices.level().getRomZoneId());
                visit.startDuringLevel();
            }
            visit.launch(false, GameMode.SPECIAL_STAGE);
            var stage = assertInstanceOf(Sonic1SpecialStageProvider.class, visit.loop.getActiveSpecialStageProvider());
            assertEquals(0, stage.getCurrentStage());
            visit.until(() -> stage.pacingState().acceptedSampleOrdinal() == 39, 180);
            assertEquals(0x04, stage.pacingState().player1Held());
            visit.pressStart();
            assertEquals(State.INTRO_TEXT_FADE_IN, visit.titleState());
            visit.launch(false);
            assertEquals(0, GameServices.level().getRomZoneId());
        });
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void s3kLockOnCycleSkipsMushroomHillAndIncludesSuperEmeraldStageTwo() throws Exception {
        withTitle(true, visit -> {
            for (int zone : new int[] {0, 1, 2, 4, 8}) {
                visit.launch(true);
                assertEquals(zone, GameServices.level().getRomZoneId());
                assertEquals(0, GameServices.level().getCurrentAct());
                visit.startDuringLevel();
            }
            visit.launch(true, GameMode.SPECIAL_STAGE);
            var stage = assertInstanceOf(Sonic3kSpecialStageProvider.class, visit.loop.getActiveSpecialStageProvider());
            assertEquals(1, stage.getCurrentStage());
            assertTrue(GameServices.module().getGameService(Sonic3kSpecialStageManager.class).isSuperEmeraldMode());
            visit.until(() -> stage.pacingState().player1Held() == 0x01, 300);
            visit.until(() -> stage.pacingState().interactive(), 240);
            assertTrue(stage.pacingState().player2Supported(), "The demo carries Sonic and CPU Tails into Blue Spheres");
            visit.pressStart();
            visit.advance(59);
            assertEquals(GameMode.SPECIAL_STAGE, visit.loop.getCurrentGameMode());
            visit.advance(1);
            assertEquals(State.INTRO_TEXT_FADE_IN, visit.titleState());
            visit.launch(true);
            assertEquals(0, GameServices.level().getRomZoneId());
        });
    }

    private static void verifyFullLevelDemo(Visit visit, boolean s3k) {
        visit.launch(s3k);
        var demoWorld = GameServices.worldSession();
        var level = GameServices.level();
        int startX = GameServices.camera().getFocusedSprite().getCentreX();
        visit.until(() -> (GameServices.camera().getFocusedSprite().getLogicalInputState()
                & AbstractPlayableSprite.INPUT_RIGHT) != 0, 1500);
        visit.advance(30);
        assertNotEquals(startX, GameServices.camera().getFocusedSprite().getCentreX());
        int lastLiveFrame = level.getFrameCounter();
        int scrolledFrames = 0;
        for (int i = 0; i < 1900 && visit.loop.getCurrentGameMode() != GameMode.TITLE_SCREEN; i++) {
            lastLiveFrame = level.getFrameCounter();
            // Sonic CD's end-of-tape exit before scroll (LevelFrameStep) is reachable only through this service.
            assertNull(GameServices.module().getGameService(LevelDemoPlayback.class));
            int cameraX = GameServices.camera().getX();
            visit.advance(1);
            if (visit.loop.getCurrentGameMode() == GameMode.LEVEL && GameServices.camera().getX() != cameraX) {
                scrolledFrames++;
            }
        }
        assertTrue(scrolledFrames > 0, "Cartridge demo frames still scroll");
        assertEquals(s3k ? State.INTRO_TEXT_FADE_IN : State.SEGA_LOGO, visit.titleState());
        assertNotSame(demoWorld, GameServices.worldSession());
        // Returning retires the level and clears its clock. Use the last live
        // sample, which for S3K precedes the final main-loop wait.
        assertEquals(s3k ? 1799 : 1796, lastLiveFrame, "Demo runs for the native timer budget");
    }

    private static void withTitle(boolean s3k, VisitTest test) throws IOException {
        TestEnvironment.resetEngineOnly();
        var services = EngineServices.current();
        services.configuration().setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        services.configuration().setConfigValue(SonicConfiguration.REGION, "NTSC");
        services.configuration().setConfigValue(SonicConfiguration.LOAD_TIME_SIMULATION, "NONE");
        services.configuration().setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        services.configuration().setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        try (var boot = new HeadlessGameBoot(320, 224, services, new HeadlessGameBoot.NativeGlLifecycle() {
            @Override public void initialize(HeadlessGameBoot ignored) { services.graphics().initHeadless(); }
            @Override public void close(HeadlessGameBoot ignored) { }
        })) {
            boot.setBootToTitle(true);
            var loop = boot.boot(Path.of(System.getProperty(s3k ? "s3k.rom.path" : "sonic1.rom.path")), 0, 0);
            var bindings = InputBindingFactory.supplier(services.configuration());
            var input = new InputHandler(bindings);
            loop.setInputHandler(input);
            test.run(new Visit(loop, input, bindings.get().p1Start()));
        }
    }

    @FunctionalInterface
    private interface VisitTest {
        void run(Visit visit);
    }

    private record Visit(GameLoop loop, InputHandler input, int startKey) {
        State titleState() {
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
            return loop.getTitleScreenProvider().getState();
        }

        void launch(boolean s3k) {
            launch(s3k, GameMode.LEVEL);
        }

        void launch(boolean s3k, GameMode mode) {
            // S1's PaletteFadeIn leaves the timer untouched. S3K arms it before Wait_TitleS3K.
            until(() -> titleState() == (s3k ? State.FADE_IN : State.ACTIVE), 600);
            // Six of the eight displayed flash frames carry no additional native VInt_4.
            advance(s3k ? 905 : 405);
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
            advance(1);
            assertEquals(mode, loop.getCurrentGameMode(), "Expected idle attract launch on the ROM wait");
        }

        void startDuringLevel() {
            advance(250);
            pressStart();
            assertEquals(GameMode.TITLE_SCREEN, loop.getCurrentGameMode());
        }

        void pressStart() {
            input.handleKeyEvent(startKey, GLFW_PRESS);
            loop.step();
            input.handleKeyEvent(startKey, GLFW_RELEASE);
        }

        void advance(int frames) {
            for (int i = 0; i < frames; i++) loop.step();
        }

        void until(BooleanSupplier reached, int limit) {
            for (int i = 0; i < limit && !reached.getAsBoolean(); i++) loop.step();
            assertTrue(reached.getAsBoolean(), "Expected transition within " + limit + " frames");
        }
    }
}
