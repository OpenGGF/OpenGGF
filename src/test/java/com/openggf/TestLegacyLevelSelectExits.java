package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.data.PhysicalImage;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomImageCatalogue;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelSelectProvider;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.kis2.Kis2LevelSelect;
import com.openggf.graphics.FadeManager.FadeState;
import com.openggf.tests.RomTestUtils;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Pins the pre-existing GameLoop handoff for the legacy cartridge menus. */
class TestLegacyLevelSelectExits {
    @ParameterizedTest
    @CsvSource({"S1,false", "S1,true", "S2,false", "S2,true", "KIS2,false", "KIS2,true"})
    void legacyMenuKeepsItsModeFadeDestinationAndWorld(String cartridge, boolean special) throws Exception {
        var rom = cartridge.equals("S1") ? RomTestUtils.ensureSonic1RomAvailable()
                : RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(rom != null, cartridge + " ROM not available for level-select transition");
        var configuration = GameServices.configuration();
        String previousMain = configuration.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
        String previousSonic2Rom = configuration.getString(SonicConfiguration.SONIC_2_ROM);
        configuration.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE,
                cartridge.equals("KIS2") ? "knuckles" : "sonic");
        GameServices.graphics().initHeadless();
        try (var boot = new HeadlessGameBoot(320, 224)) {
            if (cartridge.equals("KIS2")) {
                String chip = System.getProperty("kis2.rom.path");
                assumeTrue(chip != null && !chip.isBlank(), "KiS2 lock-on ROM not available");
                var catalogue = new RomImageCatalogue(List.of(PhysicalImage.probe(Path.of(chip))), Map.of(), false);
                assertTrue(catalogue.isAvailable(RomIdentity.KIS2));
                configuration.setConfigValue(SonicConfiguration.SONIC_2_ROM, chip);
                GameServices.rom().reloadCatalogue();
            }
            var loop = boot.boot(rom.toPath(), 0, 0);
            loop.initializeLevelSelectMode();
            var menu = loop.getLevelSelectProvider();
            if (cartridge.equals("KIS2")) assertInstanceOf(Kis2LevelSelect.class, menu);
            until(loop, () -> menu.getState() == LevelSelectProvider.State.ACTIVE);
            for (int i = 0; i < 40 && (special ? !menu.isSpecialStageSelected()
                    : menu.getSelectedZoneAct() != 1); i++) {
                step(loop, INPUT_DOWN, false);
                step(loop, 0, false);
            }
            if (special) assertTrue(menu.isSpecialStageSelected());
            else assertEquals(1, menu.getSelectedZoneAct());

            var world = SessionManager.getCurrentWorldSession();
            var gameplay = SessionManager.getCurrentGameplayMode();
            var save = world.getSaveSessionContext();
            GameServices.gameState().addScore(1000);
            List<GameMode> modes = new ArrayList<>();
            loop.setGameModeChangeListener((from, to) -> modes.add(to));
            step(loop, 0, true);

            if (special) {
                assertEquals(List.of(GameMode.LEVEL, GameMode.SPECIAL_STAGE), modes);
                assertEquals(FadeState.FADING_TO_WHITE, GameServices.fade().getState());
                assertEquals(0, loop.getActiveSpecialStageProvider().getCurrentStage());
                assertEquals(0, GameServices.level().getCurrentAct());
                assertEquals(1000, GameServices.gameState().getScore());
                var provider = loop.getActiveSpecialStageProvider();
                int fadeFrames = 0;
                while (fadeFrames < 60 && provider.isEntryFadeToWhiteActive()) {
                    assertEquals(FadeState.FADING_TO_WHITE, GameServices.fade().getState());
                    step(loop, 0, false);
                    fadeFrames++;
                }
                assertEquals(22, fadeFrames);
                until(loop, () -> GameServices.fade().getState() == FadeState.FADING_FROM_WHITE);
            } else {
                assertEquals(GameMode.LEVEL_SELECT, loop.getCurrentGameMode());
                assertEquals(FadeState.FADING_TO_BLACK, GameServices.fade().getState());
                assertEquals(0, GameServices.level().getCurrentAct());
                until(loop, () -> GameServices.fade().getState() == FadeState.FADING_FROM_BLACK);
                assertEquals(List.of(GameMode.LEVEL, GameMode.TITLE_CARD), modes);
                assertEquals(0, GameServices.level().getCurrentZone());
                assertEquals(1, GameServices.level().getCurrentAct());
                assertEquals(0, GameServices.gameState().getScore());
            }
            assertSame(world, SessionManager.getCurrentWorldSession());
            assertSame(gameplay, SessionManager.getCurrentGameplayMode());
            assertSame(save, world.getSaveSessionContext());
        } finally {
            configuration.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, previousMain);
            configuration.setConfigValue(SonicConfiguration.SONIC_2_ROM, previousSonic2Rom);
            GameServices.rom().reloadCatalogue();
        }
    }

    private static void until(GameLoop loop, BooleanSupplier ready) {
        for (int i = 0; i < 600 && !ready.getAsBoolean(); i++) step(loop, 0, false);
        assertTrue(ready.getAsBoolean(), () -> loop.getCurrentGameMode() + " " + GameServices.fade().getState());
    }

    private static void step(GameLoop loop, int direction, boolean accept) {
        int action = accept ? InputActionMasks.ACTION_A : 0;
        loop.getInputHandler().setLogicalOverride(LogicalInputSnapshot.ofPlayers(
                PlayerInputState.of(direction, direction, action, action, accept, accept),
                PlayerInputState.neutral()));
        loop.step();
    }
}
