package com.openggf.game.sonic3k.levelselect;

import com.openggf.GameLoop;
import com.openggf.audio.AudioRequestObserver;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelSelectProvider;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.control.InputActionMasks.ACTION_B;
import static com.openggf.control.InputActionMasks.ACTION_C;
import static com.openggf.sprites.playable.AbstractPlayableSprite.*;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kLevelSelect {
    // LS_Level_Order (sonic3k.asm:10169-10202).
    private static final int[] ROM_ORDER = {
            0x0000, 0x0001, 0x0100, 0x0101, 0x0200, 0x0201, 0x0300, 0x0301,
            0x0500, 0x0501, 0x0600, 0x0601, 0x0700, 0x0701, 0x0400, 0x0401,
            0x0800, 0x0801, 0x0900, 0x0901, 0x1600, 0x1601, 0x0A00, 0x0A01,
            0x0B00, 0x0B01, 0x0C00, 0x1700, 0x1400, 0x1500, 0x4000, 0x4001, 0xFFFF
    };

    private final InputHandler input = new InputHandler();
    private Sonic3kLevelSelectManager menu;
    private GameLoop loop;

    @BeforeEach
    void openMenu() throws Exception {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        loop = new GameLoop(input);
        loop.setGameplayMode(fixture.gameplayMode());
        loop.setGameMode(GameMode.LEVEL_SELECT);
        menu = (Sonic3kLevelSelectManager) loop.getLevelSelectProvider();
        menu.initialize();
        for (int frame = 0; frame < 32; frame++) menu.update(input);
        assertEquals(LevelSelectProvider.State.ACTIVE, menu.getState());
    }

    @Test
    void walksAllRomWordsAndDecodedZoneActs() {
        for (int index = 0; index < ROM_ORDER.length; index++) {
            int word = ROM_ORDER[index];
            assertEquals(index, menu.getSelectedIndex());
            assertEquals(word, menu.getSelectedZoneAct(), "row " + index);
            assertEquals(word < 0x4000 ? word >>> 8 : -1, menu.getSelectedZone(), "row " + index);
            assertEquals(word < 0x4000 ? word & 0xFF : -1, menu.getSelectedAct(), "row " + index);
            press(INPUT_DOWN, 0, false);
        }
        assertEquals(0, menu.getSelectedIndex());
        press(INPUT_UP, 0, false);
        assertEquals(32, menu.getSelectedIndex());
    }

    @Test
    void switchesColumnsAndEditsSoundTestWithNativeButtons() {
        press(INPUT_LEFT, 0, false);
        assertEquals(18, menu.getSelectedIndex());
        press(INPUT_RIGHT, 0, false);
        assertEquals(0, menu.getSelectedIndex());
        select(14);
        press(INPUT_LEFT, 0, false);
        assertEquals(32, menu.getSelectedIndex());
        press(INPUT_LEFT, 0, false);
        assertEquals(0, menu.getSoundTestValue(), "left clamps at $00");
        for (int i = 0; i < 15; i++) press(0, ACTION_A, false);
        for (int i = 0; i < 15; i++) press(INPUT_RIGHT, 0, false);
        assertEquals(0xFF, menu.getSoundTestValue());
        press(INPUT_RIGHT, 0, false);
        assertEquals(0, menu.getSoundTestValue());
        press(0, ACTION_A, false); // $10
        List<Integer> sounds = new ArrayList<>();
        GameServices.audio().setRequestObserver((type, id) -> sounds.add(id));
        try {
            press(0, ACTION_C, false);
            press(0, ACTION_B, false);
        } finally {
            GameServices.audio().setRequestObserver(AudioRequestObserver.NONE);
        }
        assertEquals(List.of(0x10, 0xE3), sounds);
        assertFalse(menu.isExiting());
    }

    @Test
    void cCyclesTheNativeCharacterNumberWithoutLaunching() {
        for (int mode : new int[]{1, 2, 3, 0}) {
            press(0, ACTION_C, false);
            assertEquals(mode, menu.getCharacterNumber());
            assertFalse(menu.isExiting());
        }
    }

    @ParameterizedTest
    @CsvSource({"3,20", "3,22", "3,26", "3,27", "0,23", "1,23", "2,23", "2,26"})
    void deniesTheNativeCharacterAndEntryPairs(int character, int row) {
        select(row);
        assertEquals(ROM_ORDER[row], menu.getSelectedZoneAct());
        for (int i = 0; i < character; i++) press(0, ACTION_C, false);
        press(0, 0, true);
        assertFalse(menu.isExiting());
    }

    @ParameterizedTest
    @CsvSource({"20,22,0", "21,22,1", "27,23,0"})
    void startsRomBossAndHiddenPalaceActs(int row, int zone, int act) {
        launch(row);
        advanceUntil(() -> GameServices.level().getCurrentZone() == zone
                && GameServices.level().getCurrentAct() == act);
        assertEquals("tails", GameServices.camera().getFocusedSprite().getCode());
    }

    @ParameterizedTest
    @CsvSource({"28,GLOWING_SPHERE", "29,SLOT_MACHINE"})
    void startsBonusRuntime(int row, BonusStageType type) {
        launch(row);
        advanceUntil(() -> loop.getCurrentGameMode() == GameMode.BONUS_STAGE);
        assertEquals(type, GameServices.bonusStage().getActiveType());
    }

    @ParameterizedTest
    @CsvSource({"30,0", "31,7"})
    void startsSpecialStageSets(int row, int stage) {
        launch(row);
        advanceUntil(() -> loop.getCurrentGameMode() == GameMode.SPECIAL_STAGE);
        assertEquals(stage, GameServices.module().getSpecialStageProvider().getCurrentStage());
    }

    @Test
    void startOnSoundTestReturnsToSegaScreen() {
        press(INPUT_UP, 0, false);
        launch(32);
        advanceUntil(() -> loop.getCurrentGameMode() == GameMode.TITLE_SCREEN);
    }

    private void launch(int row) {
        select(row);
        assertEquals(ROM_ORDER[row], menu.getSelectedZoneAct());
        if (row != 32) {
            press(0, ACTION_C, false);
            press(0, ACTION_C, false); // Tails, except DDZ1 which is not tested as a launch here.
        }
        setInput(0, 0, true);
        loop.step();
        setInput(0, 0, false);
    }

    private void advanceUntil(java.util.function.BooleanSupplier arrived) {
        for (int frame = 0; frame < 300 && !arrived.getAsBoolean(); frame++) loop.step();
        assertTrue(arrived.getAsBoolean(), "mode " + loop.getCurrentGameMode());
    }

    private void select(int row) {
        int from = menu.getSelectedIndex();
        for (int i = from; i < row; i++) press(INPUT_DOWN, 0, false);
    }

    private void press(int direction, int action, boolean start) {
        setInput(direction, action, start);
        menu.update(input);
        setInput(0, 0, false);
        menu.update(input);
    }

    private void setInput(int direction, int action, boolean start) {
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, action, action, start, start),
                PlayerInputState.of(0, 0, 0, 0, false, false)));
    }
}
