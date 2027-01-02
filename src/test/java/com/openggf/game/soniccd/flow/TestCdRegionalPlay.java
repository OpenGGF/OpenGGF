package com.openggf.game.soniccd.flow;

import com.openggf.audio.GameSound;
import com.openggf.configuration.FrameRateResolver;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.internal.LevelDemoPlayback;
import com.openggf.game.launch.HostedMediaLaunch;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdStageDemo;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.player.CdPlayerStage;
import com.openggf.game.soniccd.program.CdProgramFlow;
import com.openggf.game.soniccd.program.CdStageExit;
import com.openggf.game.soniccd.program.CdStageResult;
import com.openggf.sprites.NativePositionOps;
import com.openggf.tests.TestEnvironment;
import com.openggf.tools.HeadlessGameBoot;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The player's actual launch, title and save path, with the US replay boundary kept separate. */
class TestCdRegionalPlay {
    @TempDir Path saves;

    private record DemoEnd(int centreX, int centreY, int rings) { }

    @AfterEach
    void reset() {
        GameServices.configuration().clearSessionOverride(SonicConfiguration.REGION);
        TestEnvironment.resetAll();
    }

    @Test
    void quartzQuadrantTunnelPlaysTheRegionalRollSoundOnlyOnEntry() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R51A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var player = GameServices.camera().getFocusedSprite();
            var stage = CdPlayerStage.of(player);
            // R51A places the ordinary roll tunnel ($5B) at foreground column 6, row 2.
            NativePositionOps.writeXPosResetSubpixel(player, 0x680);
            NativePositionOps.writeYPosResetSubpixel(player, 0x2A0);
            assertFalse(player.getRolling());
            try (var sounds = GameServices.audio().openMovementAudio(player)) {
                assertNotNull(sounds);
                sounds.beginStep();
                stage.applySpecialChunks(player);
                assertTrue(player.getRolling());
                assertEquals(disc.variant() == CdReleaseVariant.USA ? null : GameSound.ROLLING, sounds.localSound());
                sounds.beginStep();
                stage.applySpecialChunks(player);
                assertTrue(player.getRolling());
                assertNull(sounds.localSound(), "staying in the tunnel must not restart the effect");
            }
        }
    }

    @Test
    void titleTimeoutPlaysEachRegionalStageDemoAndReturnsToTheMenu() throws Exception {
        for (var variant : List.of(CdReleaseVariant.JAPAN, CdReleaseVariant.EUROPE)) {
            var cue = CdTestMedia.disc(variant);
            try (var ignored = CdTestMedia.withoutDiscProperties(); var launch = new HostedMediaLaunch()) {
                System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, cue.toString());
                var opened = launch.openSession(GameId.SCD, GameServices.configuration());
                try (var game = new CdFlowHarness(opened, 320)) {
                    for (var demo : CdStageDemo.values()) {
                        // Skip the intervening movie or special stage. Let the title
                        // time out and the stage play the input words from its own file.
                        game.scenes.flow().titleExited(CdProgramFlow.EXIT_DEMO);
                        game.until(() -> game.loop.getCurrentGameMode() == GameMode.LEVEL, 6000, 0);
                        assertEquals(demo, game.level().demo());
                        assertEquals(variant, game.level().variant());
                        if (demo == CdStageDemo.R82A) {
                            // StageObjectMaps selects the legacy layout only in this demo
                            // (R8 Shared.asm:154-165). The retail spring here uses subtype $0A.
                            assertTrue(game.level().getObjects().stream().anyMatch(o -> o.objectId() == 0x0A
                                    && o.x() == 7695 && o.y() == 784 && o.subtype() == 8));
                        }
                        // The last input still runs the objects before LevelStart clears demoMode
                        // (Level/Main.asm:400-406). Both regional discs reach these native positions.
                        var playback = game.module.getGameService(LevelDemoPlayback.class);
                        assertNotNull(playback);
                        game.until(playback::hasFinished, 3200, 0);
                        var end = game.row();
                        DemoEnd expected = switch (demo) {
                            case R11A -> new DemoEnd(5462, 363, 22);
                            case R43C -> new DemoEnd(2575, 1457, 4);
                            case R82A -> new DemoEnd(7445, 703, 12);
                        };
                        assertEquals(expected, new DemoEnd(end.x(), end.y(), end.rings()), variant + " " + demo);
                        game.until(() -> game.loop.getCurrentGameMode() == GameMode.TITLE_SCREEN, 300, 0);
                    }
                }
            }
            TestEnvironment.resetAll();
        }
    }

    @Test
    void continueReadsTheJapaneseCheckpointOnTheOtherTwoDiscs() throws Exception {
        for (var variant : List.of(CdReleaseVariant.JAPAN, CdReleaseVariant.EUROPE, CdReleaseVariant.USA)) {
            var cue = CdTestMedia.disc(variant);
            var config = GameServices.configuration();
            // A caller can own the clock, for example when recording a movie.
            config.setSessionOverride(SonicConfiguration.REGION, "NTSC");
            try (var ignored = CdTestMedia.withoutDiscProperties(); var launch = new HostedMediaLaunch()) {
                System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, cue.toString());
                var opened = launch.open(GameId.SCD, config, saves);
                assertEquals(60, FrameRateResolver.simulation(config));
                try (var game = new CdFlowHarness(opened, 320)) {
                    if (variant == CdReleaseVariant.JAPAN) {
                        // RunR1 writes the next zone after all three stage programs have returned.
                        var flow = game.scenes.flow();
                        flow.titleExited(CdProgramFlow.EXIT_NEW_GAME);
                        flow.stageEnded(CdStageResult.cleared(3, CdStageResult.TIME_PRESENT, false, 0));
                        flow.stageEnded(CdStageResult.cleared(3, CdStageResult.TIME_PRESENT, false, 0));
                        flow.stageEnded(CdStageResult.cleared(3, CdStageResult.TIME_FUTURE, false, 0));
                        assertTrue(Files.isRegularFile(saves.resolve("soniccd/slot0.json")));
                    } else {
                        game.selectTitleOption(0); // Continue is now the default.
                        game.until(() -> game.loop.getCurrentGameMode() == GameMode.LEVEL, 900, 0);
                        assertEquals(CdStagePayload.R31A, game.level().payload());
                        assertEquals(variant, game.level().variant());
                    }
                }
            }
            assertTrue(config.hasSessionOverride(SonicConfiguration.REGION));
            assertEquals("NTSC", config.getString(SonicConfiguration.REGION));
            config.clearSessionOverride(SonicConfiguration.REGION);
            TestEnvironment.resetAll();
        }
    }

    @Test
    void allRetailDiscsReachPlayablePalmtreePanicAndRestoreTheHostClock() throws Exception {
        for (var variant : CdReleaseVariant.values()) {
            var cue = CdTestMedia.disc(variant);
            var config = GameServices.configuration();
            int previous = FrameRateResolver.simulation(config);
            Path save = saves.resolve(variant.name());
            try (var ignored = CdTestMedia.withoutDiscProperties(); var launch = new HostedMediaLaunch()) {
                System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, cue.toString());
                var opened = launch.open(GameId.SCD, config, save);
                assertEquals(variant == CdReleaseVariant.EUROPE ? 50 : 60, FrameRateResolver.simulation(config));
                if (variant == CdReleaseVariant.USA) CdHostedMedia.requireUsa(opened.source());
                else assertThrows(IOException.class, () -> CdHostedMedia.requireUsa(opened.source()));
                try (var game = new CdFlowHarness(opened, 320)) {
                    game.newGame();
                    assertEquals(variant == CdReleaseVariant.EUROPE ? 50 : 60,
                            FrameRateResolver.simulation(GameServices.configuration()));
                    game.until(() -> !game.row().ctrlLocked() && !game.row().fading(), 600, 0);
                    assertEquals(variant, game.level().variant());
                    assertEquals(CdStagePayload.R11A, game.level().payload());
                    int start = game.player().getCentreX();
                    game.until(() -> game.player().getCentreX() > start + 64, 150, CdFlowHarness.RIGHT);
                    CdStageExit.actCleared(GameServices.level().getObjectManager().getObjectServices());
                    game.until(() -> game.level() != null && game.level().payload() == CdStagePayload.R12A, 1200, 0);
                    assertEquals(variant, game.level().variant());
                    assertTrue(Files.isRegularFile(save.resolve("soniccd/slot0.json")));
                    game.until(() -> !game.row().ctrlLocked() && !game.row().fading(), 600, 0);
                    var state = GameServices.gameState();
                    int lives = state.getLives();
                    game.step(0, 0, true);
                    assertTrue(state.isGamePaused());
                    game.step(0, CdFlowHarness.A, false);
                    if (variant != CdReleaseVariant.USA) {
                        assertTrue(state.isGamePaused());
                        assertEquals(lives, state.getLives());
                        game.idle(1);
                        // Extra buttons neither complete a partial chord nor block a native A+B+C press.
                        game.step(0, CdFlowHarness.A | CdFlowHarness.B | InputActionMasks.ACTION_XYZ, false);
                        assertTrue(state.isGamePaused());
                        assertEquals(lives, state.getLives());
                        game.idle(1);
                        int extra = variant == CdReleaseVariant.EUROPE ? InputActionMasks.ACTION_X : 0;
                        game.step(0, InputActionMasks.ACTION_ABC | extra, false);
                    }
                    assertFalse(state.isGamePaused());
                    assertEquals(lives - 1, state.getLives());
                }
            }
            assertEquals(previous, FrameRateResolver.simulation(config));
            assertFalse(config.hasSessionOverride(SonicConfiguration.REGION));
            TestEnvironment.resetAll();
        }
    }
}
