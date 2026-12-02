package com.openggf.game.debug;

import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.sonic3k.Sonic3kCheatFlags;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.openggf.control.InputActionMasks.*;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;

class TestCartridgeDebugPlacement {
    enum Contract { ENTRY_EXIT, CATALOGUE, PLACEMENT, CURSOR, EXIT_STATE }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillTitleCheatArmsPlacementOnHeldA() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        activateWithA(unlockGreenHillTitleCheat());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillTimerFreezesWhileCheatIsArmedWithoutEnteringPlacement() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var levelState = GameServices.level().getLevelGamestate();
        levelState.setTimerFrames(120);
        fixture.stepIdleFrames(65);
        assertEquals(185, levelState.getTimerFrames(), "timer advances with the cheat off");

        activateWithA(unlockGreenHillTitleCheat());
        assertFalse(placement().isActive());
        fixture.stepIdleFrames(65);
        assertEquals(185, levelState.getTimerFrames(), "armed cheat skips the HUD timer");
    }

    private static InputHandler unlockGreenHillTitleCheat() {
        var input = new InputHandler();
        var title = GameServices.level().getGameModule().getTitleScreenProvider();
        title.initialize();
        for (int i = 0; i < 600; i++) title.update(input);

        // Tit_ActivateCheat (sonic.asm:2112-2130): two C taps before US U,D,L,R.
        for (int i = 0; i < 2; i++) {
            publish(input, 0, 0, ACTION_C, ACTION_C);
            title.update(input);
            publish(input, 0, 0, 0, 0);
            title.update(input);
        }
        for (int direction : new int[]{INPUT_UP, INPUT_DOWN, INPUT_LEFT, INPUT_RIGHT, 0}) {
            publish(input, direction, direction, 0, 0);
            title.update(input);
        }
        assertTrue(placement().isCheatUnlocked());
        assertFalse(title.isExiting(), "C at the title counts toward the cheat");
        return input;
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void lockedOnAngelIslandArmsPlacementFromThePulleyFlag() throws Exception {
        HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        var flags = GameServices.level().getGameModule().getGameService(Sonic3kCheatFlags.class);
        flags.enableDebugCheat(); // The MHZ pulley already models the word write.
        activateWithA(new InputHandler());
    }

    @ParameterizedTest
    @EnumSource(Contract.class)
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillController(Contract contract) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        verifyPlacement(contract, fixture.sprite(), 0x25, 0x26, 0, true);
    }

    @ParameterizedTest
    @EnumSource(Contract.class)
    @RequiresRom(SonicGame.SONIC_3K)
    void lockedOnAngelIslandController(Contract contract) throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        verifyPlacement(contract, fixture.sprite(), 0, 1, 9, false);
    }

    private static void activateWithA(InputHandler input) {
        publish(input, 0, 0, 0, 0);
        GameServices.sprites().publishHeldInputForLevelEvents(input);
        LevelDebugPlacement.activateOnLevelLoad(GameServices.level(), GameServices.gameState(), GameServices.sprites());
        assertFalse(placement().capture().cheatEnabled());
        publish(input, 0, 0, ACTION_A, 0);
        GameServices.sprites().publishHeldInputForLevelEvents(input);
        LevelDebugPlacement.activateOnLevelLoad(GameServices.level(), GameServices.gameState(), GameServices.sprites());
        assertTrue(placement().capture().cheatEnabled());
    }

    private static void verifyPlacement(Contract contract, AbstractPlayableSprite player,
                                        int firstId, int secondId, int placedSubtype, boolean sonic1) {
        var level = GameServices.level();
        var camera = GameServices.camera();
        short minY = camera.getMinY();
        short bottom = camera.getMaxYTarget();

        frame(0, 0, ACTION_B, ACTION_B);
        assertFalse(placement().isActive(), "B alone requires the armed cheat");
        frame(0, 0, 0, 0);
        placement().enableCheat();
        player.setXSpeed((short) 0x300);
        frame(0, 0, ACTION_B, ACTION_B);
        assertTrue(placement().isActive(), "B enters native placement");
        frame(0, 0, 0, 0);

        switch (contract) {
            case ENTRY_EXIT -> {
                frame(0, 0, ACTION_B, ACTION_B);
                assertFalse(placement().isActive());
            }
            case CATALOGUE -> {
                var provider = LevelDebugPlacement.provider(level);
                assertEquals(firstId, provider.entries(level).getFirst().objectId());
                frame(0, 0, ACTION_A, ACTION_A);
                assertEquals(1, placement().capture().selected());
                assertEquals(secondId, provider.entries(level).get(1).objectId());
                frame(0, 0, ACTION_A | ACTION_C, ACTION_C);
                assertEquals(0, placement().capture().selected());
            }
            case PLACEMENT -> {
                frame(0, 0, ACTION_A, ACTION_A);
                for (int i = 0; i < 22; i++) frame(INPUT_RIGHT, i == 0 ? INPUT_RIGHT : 0, 0, 0);
                int cursorX = player.getCentreX();
                int cursorY = player.getCentreY();
                frame(0, 0, ACTION_C, ACTION_C);
                assertTrue(level.getObjectManager().getActiveObjects().stream().anyMatch(object -> {
                    var spawn = object.getSpawn();
                    return spawn.objectId() == secondId && spawn.subtype() == placedSubtype
                            && spawn.x() == cursorX && spawn.y() == cursorY;
                }));
            }
            case CURSOR -> verifyCursorMotion(player);
            case EXIT_STATE -> {
                camera.setMinYCurrent((short) (minY + 8));
                camera.setMaxYTarget((short) (bottom + 8));
                frame(0, 0, ACTION_B, ACTION_B);
                assertFalse(placement().isActive());
                assertEquals(sonic1 ? minY : minY + 8, camera.getMinY());
                assertEquals(sonic1 ? bottom : bottom + 8, camera.getMaxYTarget());
                assertEquals(sonic1 ? 0x300 : 0, player.getXSpeed());
                assertEquals(0, player.getXSubpixelRaw());
                assertEquals(0, player.getYSubpixelRaw());
                if (!sonic1) assertTrue(player.getAir());
            }
        }
    }

    private static void verifyCursorMotion(AbstractPlayableSprite player) {
        int start = x(player);
        frame(INPUT_RIGHT, INPUT_RIGHT, 0, 0);
        assertEquals(0x10000, x(player) - start);
        for (int i = 0; i < 11; i++) frame(INPUT_RIGHT, 0, 0, 0);
        assertEquals(0x10000, x(player) - start);
        frame(INPUT_RIGHT, 0, 0, 0);
        assertEquals(0x21000, x(player) - start);
        for (int i = 0; i < 245; i++) frame(INPUT_RIGHT, 0, 0, 0);
        int before = x(player);
        frame(INPUT_RIGHT, 0, 0, 0);
        assertEquals(16 << 16, x(player) - before);
    }

    private static LevelDebugPlacement placement() {
        return LevelDebugPlacement.of(GameServices.gameState());
    }

    private static int x(AbstractPlayableSprite player) {
        return player.getCentreX() << 16 | player.getXSubpixelRaw();
    }

    private static void frame(int held, int pressed, int actionHeld, int actionPressed) {
        var input = new InputHandler();
        publish(input, held, pressed, actionHeld, actionPressed);
        GameServices.sprites().update(input);
    }

    private static void publish(InputHandler input, int held, int pressed, int actionHeld, int actionPressed) {
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(held, pressed, actionHeld, actionPressed, false, false),
                PlayerInputState.neutral()));
    }
}
