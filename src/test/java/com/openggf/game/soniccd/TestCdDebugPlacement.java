package com.openggf.game.soniccd;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.title.secrets.CdSecretsScreen;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.EngineServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.HeadlessTestRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static com.openggf.control.InputActionMasks.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

class TestCdDebugPlacement {
    @TempDir Path configDir;

    enum Contract { CHEAT, ENTRY_EXIT, CATALOGUE, PLACEMENT, CURSOR, EXIT_STATE }

    @ParameterizedTest
    @EnumSource(Contract.class)
    void palmtreePanicPresent(Contract contract) throws Exception {
        TestEnvironment.resetAll();
        var previous = EngineServices.current();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var player = CdFixtureReplay.boot(configDir, disc, CdStagePayload.R11A);
            var level = GameServices.level();
            var placement = LevelDebugPlacement.of(GameServices.gameState());
            frame(0, 0, ACTION_B);
            assertFalse(placement.isActive());

            if (contract == Contract.CHEAT) {
                unlockFromSoundTest(level.getGameModule().getGameService(CdSceneCoordinator.class));
                assertTrue(placement.isCheatUnlocked());
            } else {
                placement.enableCheat();
            }

            frame(0, 0, 0);
            player.setXSpeed((short) 0x280);
            frame(0, 0, ACTION_B);
            assertTrue(placement.isActive());
            switch (contract) {
                case CHEAT -> assertTrue(placement.capture().cheatEnabled());
                case ENTRY_EXIT -> {
                    frame(0, 0, ACTION_B);
                    assertFalse(placement.isActive());
                }
                case CATALOGUE -> {
                    var catalogue = LevelDebugPlacement.provider(level).entries(level);
                    assertEquals(0x35, catalogue.getFirst().objectId());
                    frame(0, 0, ACTION_A);
                    assertEquals(1, placement.capture().selected());
                    assertEquals(0x2F, catalogue.get(1).objectId());
                }
                case PLACEMENT -> {
                    frame(0, 0, ACTION_A);
                    int cursorX = player.getCentreX();
                    int cursorY = player.getCentreY();
                    frame(0, 0, ACTION_C | ACTION_B);
                    assertTrue(level.getObjectManager().getActiveObjects().stream().anyMatch(object -> {
                        var spawn = object.getSpawn();
                        return spawn.objectId() == 0x2F && spawn.x() == cursorX && spawn.y() == cursorY;
                    }));
                    assertFalse(placement.isActive(), "B also exits on the C placement frame");
                }
                case CURSOR -> {
                    int start = x(player);
                    frame(INPUT_RIGHT, INPUT_RIGHT, 0);
                    assertEquals(0x6000, x(player) - start);
                    for (int step = 4; step <= 65; step++) {
                        int before = x(player);
                        frame(INPUT_RIGHT, 0, 0);
                        assertEquals(Math.min(step << 13, 0x80000), x(player) - before);
                    }
                }
                case EXIT_STATE -> {
                    var camera = GameServices.camera();
                    camera.setMaxYTarget((short) (camera.getMaxYTarget() + 8));
                    short bottom = camera.getMaxYTarget();
                    frame(INPUT_RIGHT, INPUT_RIGHT, 0);
                    int before = x(player);
                    frame(0, 0, ACTION_B);
                    assertFalse(placement.isActive());
                    assertEquals(bottom, camera.getMaxYTarget());
                    assertEquals(0x280, player.getXSpeed());
                    assertEquals(before, x(player));
                    assertEquals(0, player.getMappingFrame());
                }
            }
        } finally {
            SessionManager.clear();
            EngineServices.configure(previous);
            TestEnvironment.resetAll();
        }
    }

    @Test
    void palmtreePanicTimerFreezesWhileSoundTestCheatIsArmedWithoutEnteringPlacement() throws Exception {
        TestEnvironment.resetAll();
        var previous = EngineServices.current();
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue())) {
            var player = CdFixtureReplay.boot(configDir, disc, CdStagePayload.R11A);
            var runner = new HeadlessTestRunner(player);
            CdFixtureReplay.releaseTitleCard(runner);
            var level = GameServices.level();
            var levelState = level.getLevelGamestate();
            levelState.setTimerFrames(120);
            runner.stepIdleFrames(65);
            assertEquals(185, levelState.getTimerFrames(), "timer advances with the cheat off");

            unlockFromSoundTest(level.getGameModule().getGameService(CdSceneCoordinator.class));
            var placement = LevelDebugPlacement.of(GameServices.gameState());
            assertTrue(placement.capture().cheatEnabled());
            assertFalse(placement.isActive());
            runner.stepIdleFrames(65);
            assertEquals(185, levelState.getTimerFrames(), "armed cheat skips the HUD timer");
        } finally {
            SessionManager.clear();
            EngineServices.configure(previous);
            TestEnvironment.resetAll();
        }
    }

    private static void unlockFromSoundTest(CdSceneCoordinator scenes) {
        // SoundTest_Tails (Title Screen/Secrets/Sound Test.asm:202-211)
        // and the matching FM, PCM, CDDA row in SoundTest (lines 274-281).
        var menu = new CdSecretsScreen(scenes, CdNativeProgram.SNDTEST);
        var input = new InputHandler();
        menu.initialize();
        for (int i = 0; i < 64; i++) menu.update(input);
        var program = menu.soundTest();
        int[] code = {40, 12, 11};
        for (int column = 0; column < code.length; column++) {
            menuPad(input, INPUT_RIGHT, false);
            for (int tick = 0; program.soundType() != column && tick < 8; tick++) menu.update(input);
            assertEquals(column, program.soundType());
            menuPad(input, INPUT_DOWN, false);
            for (int tick = 0; program.selection()[column] != code[column] && tick < 400; tick++) {
                menu.update(input);
            }
            assertEquals(code[column], program.selection()[column]);
        }
        menuPad(input, 0, true);
        for (int i = 0; i < 64 && !program.done(); i++) menu.update(input);
        assertEquals(4, program.exitCode());
    }

    private static void menuPad(InputHandler input, int direction, boolean start) {
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, 0, 0, start, start), PlayerInputState.neutral()));
    }

    private static int x(AbstractPlayableSprite player) {
        return player.getCentreX() << 16 | player.getXSubpixelRaw();
    }

    private static void frame(int held, int pressed, int action) {
        var input = new InputHandler();
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(held, pressed, action, action, false, false), PlayerInputState.neutral()));
        GameServices.sprites().update(input);
    }
}
