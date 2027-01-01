package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.WorkshopVisits;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.platform.StorageLocations;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.*;

/** Opt-in whole-engine check. Use -Dtest=WorkshopInGame with the configured offscreen backend. */
@Isolated
@RequiresRom(SonicGame.SONIC_2)
class WorkshopInGame {
    @Test void theSameEngineCanLaunchTwoDesignsThenOneThenAnEditThenAnOrdinaryGame(@TempDir Path home)
            throws Exception {
        String flag = "openggf.characterWorkshop";
        var library = new CharacterLibrary(StorageLocations.rootedAt(home));
        var sky = library.save(CharacterRecipe.create("Sky", CharacterRecipe.Moves.SONIC).painted(3, 62));
        var rose = library.save(CharacterRecipe.create("Rose", CharacterRecipe.Moves.SONIC).painted(3, 467));
        String original = System.setProperty(flag, "true");
        try {
            LiveEngineScript.play(home, 640, 448, config -> {
                config.setConfigValue(SONIC_2_ROM, RomTestUtils.ensureSonic2RomAvailable().getAbsolutePath());
                config.setConfigValue(SHOW_LEGAL_DISCLAIMER_ON_STARTUP, false);
                config.setConfigValue(MASTER_TITLE_SCREEN_ON_STARTUP, true);
                config.setConfigValue(SETUP_GUIDE, "done");
                config.setConfigValue(TITLE_SCREEN_ON_STARTUP, false);
                config.setConfigValue(LEVEL_SELECT_ON_STARTUP, false);
                config.setConfigValue(MAIN_CHARACTER_CODE, "sonic");
                config.setConfigValue(SIDEKICK_CHARACTER_CODE, "");
                config.setConfigValue(AUDIO_MUSIC_VOLUME, 0);
                config.setConfigValue(AUDIO_SFX_VOLUME, 0);
            }, live -> {
                title(live);
                var engine = live.engine();
                WorkshopVisits.openExtras(live);
                up(live, 5);
                live.tap(GLFW_KEY_RIGHT);
                down(live, 2);
                choose(live, 3);
                up(live, 4);
                live.tap(GLFW_KEY_RIGHT);
                down(live, 1);
                choose(live, 2);
                play(live, List.of(sky.design(), rose.design()));
                returnToHub(live);

                WorkshopVisits.openExtras(live);
                up(live, 3);
                choose(live, 3);
                play(live, List.of(sky.design()));
                returnToHub(live);

                WorkshopVisits.openExtras(live);
                up(live, 3);
                choose(live, 3);
                for (int i = 0; i < 3; i++) live.tap(GLFW_KEY_RIGHT); // individual fur swatch
                down(live, 1);
                live.tap(GLFW_KEY_RIGHT);
                down(live, 4);
                live.tap(GLFW_KEY_ENTER);
                var edited = sky.design().painted(3, 126);
                assertTrue(library.list().entries().contains(new CharacterLibrary.Entry(sky.id(), edited)));
                play(live, List.of(edited));
                returnToHub(live);

                live.inEngine(() -> engine.getGameLoop().launchGameByEntry(MasterTitleScreen.GameEntry.SONIC_2, () -> {}));
                level(live);
                assertSame(engine, live.engine());
                var world = GameServices.level().getWorldSession();
                assertNull(world.resolvedGameModule().getGameService(WorkshopLaunch.class));
                assertNull(CoopRoster.from(world));
                assertTrue(GameServices.sprites().getRegisteredSidekicks().isEmpty());
            });
        } finally {
            if (original == null) System.clearProperty(flag);
            else System.setProperty(flag, original);
        }
    }

    private static void title(LiveEngineScript live) {
        live.until("title", 600, () -> live.engine().getCurrentGameMode() == GameMode.MASTER_TITLE_SCREEN);
        live.frames(48);
    }

    private static void returnToHub(LiveEngineScript live) {
        live.inEngine(live.engine().getGameLoop()::returnToMasterTitle);
        title(live);
    }

    private static void choose(LiveEngineScript live, int row) {
        live.tap(GLFW_KEY_ENTER);
        down(live, row);
        live.tap(GLFW_KEY_ENTER);
        live.tap(GLFW_KEY_ENTER);
    }

    private static void play(LiveEngineScript live, List<CharacterRecipe> expected) {
        down(live, 6);
        live.tap(GLFW_KEY_ENTER);
        level(live);
        var world = GameServices.level().getWorldSession();
        assertEquals(new WorkshopLaunch(expected), world.resolvedGameModule().getGameService(WorkshopLaunch.class));
        var roster = CoopRoster.from(world);
        if (expected.size() == 1) assertNull(roster);
        else assertEquals(2, roster.members().size());
        assertEquals(expected.size() - 1, GameServices.sprites().getRegisteredSidekicks().size());
    }

    private static void level(LiveEngineScript live) {
        live.until("gameplay", 900, () -> live.engine().getCurrentGameMode() == GameMode.LEVEL
                && GameServices.levelOrNull() != null && GameServices.level().getCurrentLevel() != null);
        live.frames(10);
    }

    private static void up(LiveEngineScript live, int count) {
        for (int i = 0; i < count; i++) live.tap(GLFW_KEY_UP);
    }

    private static void down(LiveEngineScript live, int count) {
        for (int i = 0; i < count; i++) live.tap(GLFW_KEY_DOWN);
    }
}
