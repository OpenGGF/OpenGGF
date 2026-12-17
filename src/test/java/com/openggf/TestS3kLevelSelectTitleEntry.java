package com.openggf;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelSelectProvider;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Start stages from the locked-on S3K level select. The title card loads at
 * loc_62B6 (sonic3k.asm:7762-7767) and waits at loc_62CC (sonic3k.asm:7769-7780).
 * Both Doomsday entries request art on the first pass over the level's objects
 * at loc_6468 (sonic3k.asm:7880-7885). DDZ_ScreenInit (sonic3k.asm:118859-118862)
 * installs the flight controller. It queues ArtKosM_DDZMisc at loc_815F2 (sonic3k.asm:173370-173373).
 * The $1700 final boss queues ArtKosM_DEZFinalBossMisc at loc_7FD9E (sonic3k.asm:171030-171037).
 * Hydrocity is the control.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kLevelSelectTitleEntry {
    @ParameterizedTest
    @ValueSource(ints = {0x0C00, 0x1700, 0x0100})
    void titlePrecedesTheFirstObjectPassAndTheStagePlays(int zoneAct) throws Exception {
        GameServices.graphics().initHeadless();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            boot.setBootToTitle(true);
            var loop = boot.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0);
            loop.initializeLevelSelectMode();
            var menu = loop.getLevelSelectProvider();
            until(loop, () -> menu.getState() == LevelSelectProvider.State.ACTIVE);
            for (int i = 0; i < 40 && menu.getSelectedZoneAct() != zoneAct; i++) {
                step(loop, INPUT_DOWN, false);
                step(loop, 0, false);
            }
            assertEquals(zoneAct, menu.getSelectedZoneAct());

            List<Boolean> passPendingAtTitle = new ArrayList<>();
            loop.setGameModeChangeListener((from, to) -> {
                if (to == GameMode.TITLE_CARD) {
                    passPendingAtTitle.add(GameServices.level().hasPendingInitialProcessSpritesPass());
                }
            });
            step(loop, 0, true);
            until(loop, () -> !passPendingAtTitle.isEmpty() && loop.getCurrentGameMode() == GameMode.LEVEL);

            assertEquals(List.of(true), passPendingAtTitle, "title card must open before loc_6468's object pass");
            assertFalse(GameServices.level().hasPendingInitialProcessSpritesPass());
            assertEquals(zoneAct >>> 8, GameServices.level().getCurrentZone());
            assertEquals(zoneAct & 0xFF, GameServices.level().getCurrentAct());
            for (int i = 0; i < 120; i++) {
                step(loop, 0, false);
                assertEquals(GameMode.LEVEL, loop.getCurrentGameMode());
            }
        }
    }

    private static void until(GameLoop loop, BooleanSupplier ready) {
        for (int i = 0; i < 600 && !ready.getAsBoolean(); i++) step(loop, 0, false);
        assertTrue(ready.getAsBoolean(), () -> loop.getCurrentGameMode() + " " + GameServices.fade().getState());
    }

    private static void step(GameLoop loop, int direction, boolean start) {
        loop.getInputHandler().setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, 0, 0, start, start),
                PlayerInputState.neutral()));
        loop.step();
    }
}
